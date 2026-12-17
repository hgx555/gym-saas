package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.Booking;
import com.gym.entity.Coach;
import com.gym.entity.CoachLeave;
import com.gym.entity.CoachNotice;
import com.gym.entity.CoachSlot;
import com.gym.entity.Member;
import com.gym.entity.MemberNotice;
import com.gym.entity.StoreClosure;
import com.gym.mapper.BookingMapper;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.CoachNoticeMapper;
import com.gym.mapper.CoachSlotMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.MemberNoticeMapper;
import com.gym.mapper.StoreClosureMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 门店停业公告（新增功能）。
 *
 * 发布后在一个事务里完成：
 *   1. 关闭停业区间内**所有教练**的时段；
 *   2. 取消区间内尚未开课的预约，并按人退课时；
 *   3. 给**全体会员**和**全体教练**发通知；
 *   4. 停业期间禁止新预约、禁止发时段、禁止核销入场。
 */
@Service
public class StoreClosureService {

    private static final Logger log = LoggerFactory.getLogger(StoreClosureService.class);
    private static final int MAX_DAYS = 60;

    private final StoreClosureMapper closureMapper;
    private final com.gym.mapper.StoreClosureSlotMapper closureSlotMapper;
    private final CoachSlotMapper slotMapper;
    private final BookingMapper bookingMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final MemberNoticeMapper memberNoticeMapper;
    private final CoachNoticeMapper coachNoticeMapper;
    private final com.gym.mapper.CoachLeaveMapper coachLeaveMapper;
    private final CreditService creditService;
    private final AuditService auditService;
    private final TimeService timeService;

    public StoreClosureService(StoreClosureMapper closureMapper,
                               com.gym.mapper.StoreClosureSlotMapper closureSlotMapper,
                               CoachSlotMapper slotMapper,
                               BookingMapper bookingMapper, MemberMapper memberMapper,
                               CoachMapper coachMapper, MemberNoticeMapper memberNoticeMapper,
                               CoachNoticeMapper coachNoticeMapper,
                               com.gym.mapper.CoachLeaveMapper coachLeaveMapper,
                               CreditService creditService,
                               AuditService auditService, TimeService timeService) {
        this.closureMapper = closureMapper;
        this.closureSlotMapper = closureSlotMapper;
        this.slotMapper = slotMapper;
        this.bookingMapper = bookingMapper;
        this.memberMapper = memberMapper;
        this.coachMapper = coachMapper;
        this.memberNoticeMapper = memberNoticeMapper;
        this.coachNoticeMapper = coachNoticeMapper;
        this.coachLeaveMapper = coachLeaveMapper;
        this.creditService = creditService;
        this.auditService = auditService;
        this.timeService = timeService;
    }

    @Transactional
    public Map<String, Object> publish(String startText, String endText, String reason, Long operatorId) {
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(startText);
            end = LocalDate.parse(endText);
        } catch (Exception e) {
            throw new BizException(40000, "日期格式应为 yyyy-MM-dd");
        }
        if (end.isBefore(start)) {
            throw new BizException(40000, "结束日期不能早于开始日期");
        }
        if (end.isBefore(timeService.today())) {
            throw new BizException(40000, "停业结束日期不能早于今天");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_DAYS) {
            throw new BizException(40000, "单次停业不能超过 " + MAX_DAYS + " 天");
        }
        Long overlap = closureMapper.selectCount(new QueryWrapper<StoreClosure>()
                .eq("status", "ACTIVE")
                .le("start_date", end)
                .ge("end_date", start));
        if (overlap != null && overlap > 0) {
            throw new BizException(40900, "与已有停业公告的区间重叠");
        }

        StoreClosure closure = new StoreClosure();
        closure.setStartDate(start);
        closure.setEndDate(end);
        closure.setReason(reason);
        closure.setStatus("ACTIVE");
        closure.setCreatedBy(operatorId);
        closureMapper.insert(closure);

        // 1) 关闭区间内全部时段
        List<CoachSlot> slots = slotMapper.selectList(new QueryWrapper<CoachSlot>()
                .in("status", "OPEN", "FULL")
                .apply("DATE(start_at) BETWEEN {0} AND {1}", start, end));
        List<Long> slotIds = new ArrayList<>();
        for (CoachSlot slot : slots) {
            slotIds.add(slot.getId());
            slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                    .eq("id", slot.getId()).set("status", "CLOSED"));
            // 记下“这次停业关了哪些时段”，撤销时用来恢复
            com.gym.entity.StoreClosureSlot mapping = new com.gym.entity.StoreClosureSlot();
            mapping.setClosureId(closure.getId());
            mapping.setSlotId(slot.getId());
            closureSlotMapper.insert(mapping);
        }

        // 2) 取消区间内未开课预约 + 退课时
        LocalDateTime now = timeService.now();
        int cancelled = 0;
        List<Map<String, Object>> affected = new ArrayList<>();
        if (!slotIds.isEmpty()) {
            List<Booking> bookings = bookingMapper.selectList(new QueryWrapper<Booking>()
                    .in("slot_id", slotIds)
                    .eq("status", "BOOKED")
                    .ge("class_start_at", now));
            for (Booking booking : bookings) {
                int rows = bookingMapper.update(null, new UpdateWrapper<Booking>()
                        .eq("id", booking.getId())
                        .eq("status", "BOOKED")
                        .set("status", "CANCELLED")
                        .set("refunded", 1)
                        .set("settled_at", now)
                        .set("cancelled_at", now)
                        .set("cancel_note", "门店停业，系统自动取消"));
                if (rows == 0) {
                    continue;
                }
                creditService.change(booking.getMemberId(), booking.getId(), 1,
                        "CANCEL_REFUND", "门店停业自动退还");
                slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                        .eq("id", booking.getSlotId())
                        .setSql("booked = GREATEST(booked - 1, 0)"));
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("bookingId", booking.getId());
                item.put("memberId", booking.getMemberId());
                item.put("classStartAt", booking.getClassStartAt());
                affected.add(item);
                cancelled++;
            }
        }

        // 3) 全体会员 + 全体教练通知
        String title = "门店停业通知";
        String content = "门店将于 " + start + " 至 " + end + " 停业"
                + (reason == null || reason.isBlank() ? "" : "（" + reason + "）")
                + "。停业期间暂停营业与预约，已预约课程已取消并退回课时。";
        int notifiedMembers = 0;
        for (Member member : memberMapper.selectList(new QueryWrapper<Member>().isNull("cancelled_at"))) {
            MemberNotice notice = new MemberNotice();
            notice.setMemberId(member.getId());
            notice.setType("STORE_CLOSURE");
            notice.setTitle(title);
            notice.setContent(content);
            notice.setRelatedId(closure.getId());
            notice.setIsRead(0);
            memberNoticeMapper.insert(notice);
            notifiedMembers++;
        }
        int notifiedCoaches = 0;
        for (Coach coach : coachMapper.selectList(new QueryWrapper<Coach>().isNull("cancelled_at"))) {
            CoachNotice notice = new CoachNotice();
            notice.setCoachId(coach.getId());
            notice.setType("STORE_CLOSURE");
            notice.setTitle(title);
            notice.setContent(content);
            notice.setRelatedId(closure.getId());
            notice.setIsRead(0);
            coachNoticeMapper.insert(notice);
            notifiedCoaches++;
        }

        auditService.record(operatorId, "STORE_CLOSURE_PUBLISH", "store_closure", closure.getId(),
                "range=" + start + "~" + end + ",closedSlots=" + slotIds.size()
                        + ",cancelled=" + cancelled + ",members=" + notifiedMembers);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("closureId", closure.getId());
        result.put("startDate", start.toString());
        result.put("endDate", end.toString());
        result.put("closedSlots", slotIds.size());
        result.put("cancelledBookings", cancelled);
        result.put("notifiedMembers", notifiedMembers);
        result.put("notifiedCoaches", notifiedCoaches);
        result.put("affected", affected);
        log.info("门店停业发布 closureId={} 关闭时段 {} 取消预约 {} 通知会员 {} 教练 {}",
                closure.getId(), slotIds.size(), cancelled, notifiedMembers, notifiedCoaches);
        return result;
    }

    public List<StoreClosure> list() {
        return closureMapper.selectList(new QueryWrapper<StoreClosure>().orderByDesc("id"));
    }

    /**
     * 撤销停业。
     *
     * @param restoreSlots 是否同时把「这次停业关闭的时段」恢复成可约；
     *                     仍处于其它生效停业、或教练已批准请假的时段会被跳过。
     *                     已取消的预约不会自动恢复（课时已退回，会员需重新预约）。
     */
    public Map<String, Object> cancel(Long id, boolean restoreSlots, Long operatorId) {
        StoreClosure closure = closureMapper.selectById(id);
        if (closure == null) {
            throw new BizException(40400, "停业公告不存在");
        }
        if (!"ACTIVE".equals(closure.getStatus())) {
            throw new BizException(40900, "该公告当前状态不可撤销");
        }
        closureMapper.update(null, new UpdateWrapper<StoreClosure>()
                .eq("id", id).set("status", "CANCELLED").set("cancelled_at", timeService.now()));

        int restored = 0;
        int skipped = 0;
        if (restoreSlots) {
            List<com.gym.entity.StoreClosureSlot> mappings = closureSlotMapper.selectList(
                    new QueryWrapper<com.gym.entity.StoreClosureSlot>().eq("closure_id", id));
            for (com.gym.entity.StoreClosureSlot mapping : mappings) {
                CoachSlot slot = slotMapper.selectById(mapping.getSlotId());
                if (slot == null || !"CLOSED".equals(slot.getStatus())) {
                    skipped++;
                    continue;
                }
                LocalDate day = slot.getStartAt().toLocalDate();
                // 仍被别的停业覆盖，或教练当天已批准请假 → 不恢复
                if (closedOn(day) || onApprovedLeave(slot.getCoachId(), day)) {
                    skipped++;
                    continue;
                }
                int booked = slot.getBooked() == null ? 0 : slot.getBooked();
                int capacity = slot.getCapacity() == null ? 1 : slot.getCapacity();
                slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                        .eq("id", slot.getId())
                        .set("status", booked >= capacity ? "FULL" : "OPEN"));
                restored++;
            }
        }

        auditService.record(operatorId, "STORE_CLOSURE_CANCEL", "store_closure", id,
                "restoreSlots=" + restoreSlots + ",restored=" + restored + ",skipped=" + skipped);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("closureId", id);
        result.put("status", "CANCELLED");
        result.put("restoredSlots", restored);
        result.put("skippedSlots", skipped);
        return result;
    }

    /** 该教练在该日期是否有已批准请假。 */
    private boolean onApprovedLeave(Long coachId, LocalDate day) {
        List<CoachLeave> leaves = coachLeaveMapper.selectList(new QueryWrapper<CoachLeave>()
                .eq("coach_id", coachId)
                .eq("status", "APPROVED")
                .le("start_date", day)
                .ge("end_date", day));
        return !leaves.isEmpty();
    }

    /** 指定日期是否处于生效中的停业区间。 */
    public boolean closedOn(LocalDate date) {
        Long n = closureMapper.selectCount(new QueryWrapper<StoreClosure>()
                .eq("status", "ACTIVE")
                .le("start_date", date)
                .ge("end_date", date));
        return n != null && n > 0;
    }

    /** 供页面展示：当前或最近的生效停业公告。 */
    public Map<String, Object> status() {
        LocalDate today = timeService.today();
        StoreClosure current = closureMapper.selectOne(new QueryWrapper<StoreClosure>()
                .eq("status", "ACTIVE")
                .le("start_date", today)
                .ge("end_date", today)
                .last("limit 1"));
        StoreClosure upcoming = closureMapper.selectOne(new QueryWrapper<StoreClosure>()
                .eq("status", "ACTIVE")
                .gt("start_date", today)
                .orderByAsc("start_date")
                .last("limit 1"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("closed", current != null);
        data.put("current", current);
        data.put("upcoming", upcoming);
        return data;
    }
}
