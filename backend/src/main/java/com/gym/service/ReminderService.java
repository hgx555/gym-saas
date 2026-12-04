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

    private final BizReminderMapper reminderMapper;
    private final MemberMapper memberMapper;
    private final MemberCardMapper cardMapper;
    private final CheckinRecordMapper checkinMapper;
    private final CloudFunctionClient cloudClient;
    private final TimeService timeService;

    public ReminderService(BizReminderMapper reminderMapper, MemberMapper memberMapper,
                           MemberCardMapper cardMapper, CheckinRecordMapper checkinMapper,
                           CloudFunctionClient cloudClient, TimeService timeService) {
        this.reminderMapper = reminderMapper;
        this.memberMapper = memberMapper;
        this.cardMapper = cardMapper;
        this.checkinMapper = checkinMapper;
        this.cloudClient = cloudClient;
        this.timeService = timeService;
    }

    /** 手动触发：与定时触发走同一个云函数、同一套规则。 */
    public Map<String, Object> run(Long operatorId) {
        LocalDate today = timeService.today();

        List<Map<String, Object>> members = buildMemberSnapshot();
        List<String> existingKeys = todayKeys(today);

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

    /** 组装会员快照：最早到期的有效卡（续费提醒看"最近要续的那张"）+ 最后一次入场日期。 */
    private List<Map<String, Object>> buildMemberSnapshot() {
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
