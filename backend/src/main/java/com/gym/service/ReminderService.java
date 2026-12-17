package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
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
 * 每日主链路：FunctionGraph TIMER（08:00，event 无 members）→ 云函数读会员快照生成 →
 * 写入 OBS 结果对象 → 后端 08:10 @Scheduled 读取结果落库。
 * 店长手动触发仍走 run()：实时组装会员快照调同一云函数并按返回 keys 落库。
 * 幂等：快照/事件传入 existingKeys + 数据库唯一键兜底；定时结果缺失或过期时回退 run() 实时计算。
 */
@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    /** 会员快照对象键：FunctionGraph 定时触发通过 SNAPSHOT_URL 读取；后端每次调用也会先写入最新快照 */
    static final String SNAPSHOT_KEY = "snapshots/latest.json";

    /** FunctionGraph 定时触发通过 RESULT_URL 写入的提醒结果；后端 08:10 读取并落库 */
    static final String TIMER_RESULT_KEY = "snapshots/reminder-result.json";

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
        // 同一天重复触发不新增 + 连续未入场（INACTIVE_30）同一 idle 期只提醒一次
        List<String> existingKeys = existingKeysFor(today, members);

        // 同时写一份会员快照到对象存储：FunctionGraph 定时触发（event 无 members）用 SNAPSHOT_URL 读取；
        // 快照里带上 existingKeys，让定时路径也按同一规则跳过已生成的提醒。
        writeSnapshot(today, members, existingKeys);

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("today", today.toString());
        event.put("members", members);
        event.put("existingKeys", existingKeys);
        event.put("traceId", TraceIdHolder.get());
        // source 仅作标记；后端定时/手动两个入口都通过 event.members 传数据
        event.put("source", "MANUAL");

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
     * 读取 FunctionGraph 定时触发写入的提醒结果并落库（每日主链路）。
     *
     * 结果对象缺失、解析失败或不是当天时，回退 run() 实时调用云函数，保证当天提醒不丢。
     */
    public Map<String, Object> syncTimerResult() {
        LocalDate today = timeService.today();
        Map<String, Object> result = readTimerResult();
        String resultToday = result == null ? null : Objects.toString(result.get("today"), null);
        if (result == null || !today.toString().equals(resultToday)) {
            log.warn("未找到当日 FunctionGraph 定时结果（期望 {}，实际 {}），回退调用云函数实时计算", today, resultToday);
            Map<String, Object> fallback = run(null);
            fallback.put("source", "LIVE_FALLBACK");
            return fallback;
        }

        List<Map<String, Object>> members = new ArrayList<>();
        if (result.get("members") instanceof List<?> memberList) {
            for (Object item : memberList) {
                if (item instanceof Map<?, ?> raw) {
                    Map<String, Object> member = new LinkedHashMap<>();
                    raw.forEach((k, v) -> member.put(String.valueOf(k), v));
                    members.add(member);
                }
            }
        }
        List<String> keys = new ArrayList<>();
        if (result.get("keys") instanceof List<?> keyList) {
            keyList.forEach(item -> keys.add(String.valueOf(item)));
        }

        int inserted = 0;
        int duplicated = 0;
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

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("today", today.toString());
        summary.put("source", "FUNCTIONGRAPH_TIMER_RESULT");
        summary.put("scannedMembers", result.get("scannedMembers"));
        summary.put("created", result.get("created"));
        summary.put("skipped", result.get("skipped"));
        summary.put("inserted", inserted);
        summary.put("duplicated", duplicated);
        summary.put("keys", keys);
        summary.put("cloudTraceId", result.get("traceId"));
        return summary;
    }

    /** 每天 08:10 读取 FunctionGraph 定时结果落库（云函数定时任务在 08:00 执行）。 */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 10 8 * * ?")
    public void syncTimerResultScheduled() {
        try {
            log.info("FunctionGraph 定时提醒结果同步完成：{}", syncTimerResult());
        } catch (RuntimeException e) {
            log.warn("FunctionGraph 定时提醒结果同步失败：{}", e.getMessage());
        }
    }

    private Map<String, Object> readTimerResult() {
        try {
            byte[] bytes = storage.readObject(TIMER_RESULT_KEY);
            if (bytes == null || bytes.length == 0) {
                return null;
            }
            return objectMapper.readValue(bytes, new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            log.warn("读取 FunctionGraph 定时结果失败：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 每日 00:05 刷新会员快照（供 FunctionGraph 定时触发读取，REQ-F-040）。
     */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 5 0 * * ?")
    public void refreshDailySnapshot() {
        try {
            LocalDate today = timeService.today();
            List<Map<String, Object>> members = buildMemberSnapshot();
            writeSnapshot(today, members, existingKeysFor(today, members));
        } catch (RuntimeException e) {
            log.warn("每日快照刷新失败：{}", e.getMessage());
        }
    }

    /** 今天的已存在键 + 连续未入场同一 idle 期内已提醒过的 INACTIVE_30 键。 */
    private List<String> existingKeysFor(LocalDate today, List<Map<String, Object>> members) {
        List<String> keys = todayKeys(today);
        keys.addAll(suppressInactiveKeys(today, members));
        return keys;
    }

    /**
     * 同一 idle 期（上次入场/入会之后）已经提醒过 INACTIVE_30 的会员：
     * 预先把今天的 INACTIVE_30 键放入 existingKeys，让云函数跳过。
     * 会员再次入场后 baseline 变新，下一轮可以重新提醒。
     */
    private List<String> suppressInactiveKeys(LocalDate today, List<Map<String, Object>> members) {
        List<String> keys = new ArrayList<>();
        for (Map<String, Object> m : members) {
            String memberNo = Objects.toString(m.get("memberNo"), null);
            String baseline = Objects.toString(m.get("lastCheckinDate"), null);
            if (memberNo == null || baseline == null) {
                continue;
            }
            Long already = reminderMapper.selectCount(new QueryWrapper<BizReminder>()
                    .eq("biz_type", "INACTIVE_30")
                    .eq("member_no", memberNo)
                    .gt("remind_date", LocalDate.parse(baseline))
                    .lt("remind_date", today));
            if (already != null && already > 0) {
                keys.add("reminders/" + today + "/" + memberNo + "/INACTIVE_30.json");
            }
        }
        return keys;
    }

    private void writeSnapshot(LocalDate today, List<Map<String, Object>> members,
                               List<String> existingKeys) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("today", today.toString());
        snapshot.put("members", members);
        snapshot.put("existingKeys", existingKeys);
        snapshot.put("writtenAt", timeService.now().toString());
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(snapshot);
            String key = storage.put(SNAPSHOT_KEY, bytes);
            log.info("会员快照已写入 {}（{} 个会员，供定时触发读取）", key, members.size());
        } catch (Exception e) {
            log.warn("会员快照写入失败（不影响提醒生成）：{}", e.getMessage());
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
        List<BizReminder> rows = reminderMapper.selectList(qw);
        if (rows.isEmpty()) {
            return rows;
        }
        // 已注销会员不再产生/展示提醒；历史提醒保留但不进入前台/店长列表
        java.util.Set<Long> memberIds = new java.util.HashSet<>();
        for (BizReminder row : rows) {
            if (row.getMemberId() != null) memberIds.add(row.getMemberId());
        }
        if (memberIds.isEmpty()) {
            return rows;
        }
        java.util.Map<Long, Member> memberMap = new java.util.HashMap<>();
        for (Member m : memberMapper.selectBatchIds(memberIds)) {
            memberMap.put(m.getId(), m);
        }
        List<BizReminder> visible = new ArrayList<>();
        for (BizReminder row : rows) {
            Member m = memberMap.get(row.getMemberId());
            if (m != null && m.getCancelledAt() == null) {
                visible.add(row);
            }
        }
        return visible;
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
        List<Member> members = memberMapper.selectList(new QueryWrapper<Member>().isNull("cancelled_at"));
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
            // 从未入场的会员没有 lastCheckinDate：以入会（注册）日期作为计数起点，
            // 否则这类会员永远不会触发“连续 30 日未入场”提醒。
            String lastCheckin = lastCheckin(member.getId());
            if (lastCheckin == null && member.getCreatedAt() != null) {
                lastCheckin = member.getCreatedAt().toLocalDate().toString();
            }
            item.put("lastCheckinDate", lastCheckin);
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
