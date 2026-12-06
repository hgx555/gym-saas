package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.gym.client.CloudFunctionClient;
import com.gym.common.BizException;
import com.gym.common.TraceIdHolder;
import com.gym.config.TimeService;
import com.gym.entity.BizReminder;
import com.gym.entity.Member;
import com.gym.entity.MemberCard;
import com.gym.mapper.BizReminderMapper;
import com.gym.mapper.CheckinRecordMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 每日提醒（UNIT-12，REQ-F-040/041，REQ-IF-002）。
 *
 * 链路：后端组装会员快照 → 云函数按确定性对象键生成提醒 → 后端按 cloud_key 落库。
 * 幂等三层：传 existingKeys 给函数 + 函数内 OBS 判存（可选）+ 数据库唯一键兜底。
 */
@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    /** 会员快照对象键：手动触发时写入，定时触发器从这里读（ADR-08） */
    static final String SNAPSHOT_KEY = "snapshots/latest.json";

    private final BizReminderMapper reminderMapper;
    private final MemberMapper memberMapper;
    private final MemberCardMapper cardMapper;
    private final CheckinRecordMapper checkinMapper;
    private final CloudFunctionClient cloudClient;
    private final TimeService timeService;
    private final com.gym.storage.AttachmentStorage storage;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    public ReminderService(BizReminderMapper reminderMapper, MemberMapper memberMapper,
                           MemberCardMapper cardMapper, CheckinRecordMapper checkinMapper,
                           CloudFunctionClient cloudClient, TimeService timeService,
                           com.gym.storage.AttachmentStorage storage,
                           com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this.reminderMapper = reminderMapper;
        this.memberMapper = memberMapper;
        this.cardMapper = cardMapper;
        this.checkinMapper = checkinMapper;
        this.cloudClient = cloudClient;
        this.timeService = timeService;
        this.storage = storage;
        this.objectMapper = objectMapper;
    }

    /** 手动触发：与定时触发走同一个云函数、同一套规则。 */
    public Map<String, Object> run(Long operatorId) {
        LocalDate today = timeService.today();

        List<Map<String, Object>> members = buildMemberSnapshot();
        List<String> existingKeys = todayKeys(today);

        // ADR-08：先把本次会员快照写到对象存储，定时触发器明天读同一份快照，
        // 做到"手动触发"与"定时触发"同快照 + 同代码 => 结果一致。
        writeSnapshot(today, members);

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("today", today.toString());
        event.put("members", members);
        event.put("existingKeys", existingKeys);
        event.put("traceId", TraceIdHolder.get());

        JsonNode response = cloudClient.invokeReminder(event);
        int created = response.path("created").asInt();
        int skipped = response.path("skipped").asInt();

        int inserted = 0;
        int duplicated = 0;
        List<String> keys = new ArrayList<>();
        if (response.path("keys").isArray()) {
            response.path("keys").forEach(node -> keys.add(node.asText()));
        }
        for (String key : keys) {
            BizReminder reminder = toReminder(key, today, members);
            if (reminder == null) {
                continue;
            }
            try {
                reminderMapper.insert(reminder);
                inserted++;
            } catch (DuplicateKeyException e) {
                duplicated++;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("today", today.toString());
        result.put("scannedMembers", response.path("scannedMembers").asInt());
        result.put("created", created);
        result.put("skipped", skipped);
        result.put("inserted", inserted);
        result.put("duplicated", duplicated);
        result.put("cloudTraceId", response.path("traceId").asText(null));
        result.put("keys", keys);
        return result;
    }

    /**
     * 把手动触发时的会员快照写进对象存储（ADR-08）。
     *
     * 为什么需要：定时触发器在云上跑，**连不到本地 MySQL**，
     * 它只能读 OBS 里的 snapshots/latest.json。写失败不影响本次手动触发，
     * 但定时任务会拿不到数据（云函数会明确返回 warning）。
     */
    private void writeSnapshot(LocalDate today, List<Map<String, Object>> members) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("today", today.toString());
        snapshot.put("members", members);
        snapshot.put("writtenAt", timeService.now().toString());
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(snapshot);
            String key = storage.put(SNAPSHOT_KEY, bytes);
            log.info("会员快照已写入 {}（{} 个会员），供定时触发器读取", key, members.size());
        } catch (Exception e) {
            log.warn("会员快照写入失败（定时触发将拿不到数据）：{}", e.getMessage());
        }
    }

    public List<BizReminder> list(String date, Boolean handled, Long memberId) {
        QueryWrapper<BizReminder> qw = new QueryWrapper<>();
        if (date != null && !date.isBlank()) {
            qw.eq("remind_date", date);
        }
        if (handled != null) {
            qw.eq("handled", handled ? 1 : 0);
        }
        if (memberId != null) {
            qw.eq("member_id", memberId);
        }
        qw.orderByDesc("remind_date").orderByDesc("id").last("limit 100");
        return reminderMapper.selectList(qw);
    }

    /** 标记已处理（不删除，保留审计）。 */
    public BizReminder markHandled(Long id, Long operatorId) {
        BizReminder reminder = reminderMapper.selectById(id);
        if (reminder == null) {
            throw new BizException(40400, "提醒不存在");
        }
        if (reminder.getHandled() != null && reminder.getHandled() == 1) {
            return reminder;
        }
        reminder.setHandled(1);
        reminder.setHandleBy(operatorId);
        reminder.setHandleAt(timeService.now());
        reminderMapper.updateById(reminder);
        return reminder;
    }

    /** 组装会员快照：最早到期的有效卡（续费提醒看"最近要续的那张"）+ 最后一次入场日期。 */    private List<Map<String, Object>> buildMemberSnapshot() {
        List<Member> members = memberMapper.selectList(new QueryWrapper<Member>());
        List<Map<String, Object>> snapshot = new ArrayList<>();
        for (Member member : members) {
            MemberCard card = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                    .eq("member_id", member.getId())
                    .eq("status", "ACTIVE")
                    .orderByAsc("expire_date")
                    .last("limit 1"));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("memberNo", member.getMemberNo());
            item.put("expireDate", card == null || card.getExpireDate() == null
                    ? null : card.getExpireDate().toString());
            item.put("lastCheckinDate", lastCheckin(member.getId()));
            snapshot.add(item);
        }
        return snapshot;
    }

    private String lastCheckin(Long memberId) {
        var record = checkinMapper.selectOne(new QueryWrapper<com.gym.entity.CheckinRecord>()
                .eq("member_id", memberId).orderByDesc("id").last("limit 1"));
        return record == null || record.getCheckinAt() == null
                ? null : record.getCheckinAt().toLocalDate().toString();
    }

    private List<String> todayKeys(LocalDate today) {
        List<BizReminder> rows = reminderMapper.selectList(new QueryWrapper<BizReminder>()
                .eq("remind_date", today));
        List<String> keys = new ArrayList<>();
        for (BizReminder row : rows) {
            if (row.getCloudKey() != null) {
                keys.add(row.getCloudKey());
            }
        }
        return keys;
    }

    /** 从对象键还原一条提醒：reminders/{date}/{memberNo}/{type}.json */
    private BizReminder toReminder(String key, LocalDate today, List<Map<String, Object>> members) {
        String[] parts = key.split("/");
        if (parts.length < 4) {
            log.warn("无法解析对象键：{}", key);
            return null;
        }
        String memberNo = parts[2];
        String bizType = parts[3].replace(".json", "");

        Member member = memberMapper.selectOne(new QueryWrapper<Member>()
                .eq("member_no", memberNo).last("limit 1"));
        if (member == null) {
            return null;
        }

        BizReminder reminder = new BizReminder();
        reminder.setBizType(bizType);
        reminder.setMemberId(member.getId());
        reminder.setMemberNo(memberNo);
        reminder.setRemindDate(today);
        reminder.setCloudKey(key);
        reminder.setHandled(0);
        reminder.setContent(buildContent(bizType, memberNo, today, members));
        return reminder;
    }

    private String buildContent(String bizType, String memberNo, LocalDate today,
                                List<Map<String, Object>> members) {
        Map<String, Object> target = members.stream()
                .filter(m -> memberNo.equals(m.get("memberNo")))
                .findFirst().orElse(null);

        if ("INACTIVE_30".equals(bizType)) {
            String last = target == null ? null : Objects.toString(target.get("lastCheckinDate"), null);
            String days = "";
            if (last != null) {
                days = String.valueOf(java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(last), today));
            }
            return "会员 " + memberNo + " 已连续 " + days + " 天未入场，请联系会员";
        }

        String expire = target == null ? null : Objects.toString(target.get("expireDate"), null);
        String daysLeft = "";
        if (expire != null) {
            daysLeft = String.valueOf(java.time.temporal.ChronoUnit.DAYS.between(today, LocalDate.parse(expire)));
        }
        return "会员 " + memberNo + " 的会籍将于 " + expire + " 到期（还有 " + daysLeft + " 天），请及时续费";
    }
}
