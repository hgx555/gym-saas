package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.Booking;
import com.gym.entity.Coach;
import com.gym.entity.CoachLeave;
import com.gym.entity.CoachSlot;
import com.gym.entity.MemberNotice;
import com.gym.mapper.BookingMapper;
import com.gym.mapper.CoachLeaveMapper;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.CoachSlotMapper;
import com.gym.mapper.MemberNoticeMapper;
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
 * 教练请假（新增功能）。
 *
 * 流程：教练提交申请（PENDING）→ 店长批准/驳回。
 * 批准时一次性完成三件事：
 *   1. 该教练在请假区间内的时段全部置 CLOSED；
 *   2. 受影响且尚未开课的预约改 CANCELLED，并把课时退回会员；
 *   3. 给受影响会员写站内通知。
 * 请假区间内该教练也不能再发布新时段、会员也不能再预约这些日期。
 */
@Service
public class CoachLeaveService {

    private static final Logger log = LoggerFactory.getLogger(CoachLeaveService.class);
    private static final int MAX_DAYS = 30;

    private final CoachLeaveMapper leaveMapper;
    private final CoachMapper coachMapper;
    private final CoachSlotMapper slotMapper;
    private final BookingMapper bookingMapper;
    private final MemberNoticeMapper noticeMapper;
    private final CreditService creditService;
    private final AuditService auditService;
    private final TimeService timeService;

    public CoachLeaveService(CoachLeaveMapper leaveMapper, CoachMapper coachMapper,
                             CoachSlotMapper slotMapper, BookingMapper bookingMapper,
                             MemberNoticeMapper noticeMapper, CreditService creditService,
                             AuditService auditService, TimeService timeService) {
        this.leaveMapper = leaveMapper;
        this.coachMapper = coachMapper;
        this.slotMapper = slotMapper;
        this.bookingMapper = bookingMapper;
        this.noticeMapper = noticeMapper;
        this.creditService = creditService;
        this.auditService = auditService;
        this.timeService = timeService;
    }

    /** 教练提交请假申请（店长也可代提）。 */
    public CoachLeave apply(Long coachId, String startDate, String endDate, String reason) {
        Coach coach = coachMapper.selectById(coachId);
        if (coach == null) {
            throw new BizException(40400, "教练不存在");
        }
        if (coach.getCancelledAt() != null) {
            throw new BizException(40900, "该教练账号已注销");
        }
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(startDate);
            end = LocalDate.parse(endDate);
        } catch (Exception e) {
            throw new BizException(40000, "日期格式应为 yyyy-MM-dd");
        }
        if (end.isBefore(start)) {
            throw new BizException(40000, "结束日期不能早于开始日期");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_DAYS) {
            throw new BizException(40000, "单次请假不能超过 " + MAX_DAYS + " 天");
        }
        if (start.isBefore(timeService.today().minusDays(1))) {
            throw new BizException(40000, "不能为已过去的日期请假");
        }
        Long overlap = leaveMapper.selectCount(new QueryWrapper<CoachLeave>()
                .eq("coach_id", coachId)
                .in("status", "PENDING", "APPROVED")
                .le("start_date", end)
                .ge("end_date", start));
        if (overlap != null && overlap > 0) {
            throw new BizException(40900, "与已有请假区间重叠");
        }

        CoachLeave leave = new CoachLeave();
        leave.setCoachId(coachId);
        leave.setStartDate(start);
        leave.setEndDate(end);
        leave.setReason(reason);
        leave.setStatus("PENDING");
        leave.setAppliedAt(timeService.now());
        leaveMapper.insert(leave);
        return leave;
    }

    public List<Map<String, Object>> pending() {
        List<CoachLeave> rows = leaveMapper.selectList(new QueryWrapper<CoachLeave>()
                .eq("status", "PENDING").orderByAsc("start_date"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (CoachLeave row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("leave", row);
            Coach coach = coachMapper.selectById(row.getCoachId());
            item.put("coachName", coach == null ? "-" : coach.getName());
            item.put("coachNo", coach == null ? "-" : coach.getCoachNo());
            list.add(item);
        }
        return list;
    }

    /** 店长查看全部请假记录（含已批准/已驳回/注销自动驳回）。 */
    public List<Map<String, Object>> history() {
        List<CoachLeave> rows = leaveMapper.selectList(new QueryWrapper<CoachLeave>()
                .orderByDesc("id").last("limit 200"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (CoachLeave row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("leave", row);
            Coach coach = coachMapper.selectById(row.getCoachId());
            item.put("coachName", coach == null ? "-" : coach.getName());
            item.put("coachNo", coach == null ? "-" : coach.getCoachNo());
            list.add(item);
        }
        return list;
    }

    public List<CoachLeave> byCoach(Long coachId) {
        return leaveMapper.selectList(new QueryWrapper<CoachLeave>()
                .eq("coach_id", coachId).orderByDesc("id"));
    }

    /**
     * 店长批准：关时段 + 取消预约 + 退课时 + 通知会员，全部在一个事务里。
     */
    @Transactional
    public Map<String, Object> approve(Long leaveId, Long operatorId) {
        CoachLeave leave = require(leaveId);
        if (!"PENDING".equals(leave.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批");
        }

        leaveMapper.update(null, new UpdateWrapper<CoachLeave>()
                .eq("id", leaveId)
                .set("status", "APPROVED")
                .set("approved_by", operatorId)
                .set("approved_at", timeService.now()));

        // 1) 关闭区间内的时段
        List<CoachSlot> slots = slotMapper.selectList(new QueryWrapper<CoachSlot>()
                .eq("coach_id", leave.getCoachId())
                .in("status", "OPEN", "FULL")
                .apply("DATE(start_at) BETWEEN {0} AND {1}", leave.getStartDate(), leave.getEndDate()));
        List<Long> slotIds = new ArrayList<>();
        for (CoachSlot slot : slots) {
            slotIds.add(slot.getId());
            slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                    .eq("id", slot.getId()).set("status", "CLOSED"));
        }

        // 2) 取消受影响且未开课的预约 + 退课时 + 3) 写通知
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
                        .set("cancel_note", "教练请假，系统自动取消"));
                if (rows == 0) {
                    continue;
                }
                creditService.change(booking.getMemberId(), booking.getId(), 1,
                        "CANCEL_REFUND", "教练请假自动退还");
                slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                        .eq("id", booking.getSlotId())
                        .setSql("booked = GREATEST(booked - 1, 0)"));

                MemberNotice notice = new MemberNotice();
                notice.setMemberId(booking.getMemberId());
                notice.setType("COACH_LEAVE");
                notice.setTitle("课程已取消：教练请假");
                notice.setContent("教练 " + coachName(leave.getCoachId()) + " 于 "
                        + leave.getStartDate() + "~" + leave.getEndDate() + " 请假，"
                        + "你原定 " + booking.getClassStartAt() + " 的课程已取消，1 课时已退回。");
                notice.setRelatedId(booking.getId());
                notice.setIsRead(0);
                noticeMapper.insert(notice);

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("bookingId", booking.getId());
                item.put("memberId", booking.getMemberId());
                item.put("classStartAt", booking.getClassStartAt());
                affected.add(item);
                cancelled++;
            }
        }

        auditService.record(operatorId, "COACH_LEAVE_APPROVE", "coach_leave", leaveId,
                "coachId=" + leave.getCoachId() + ",slots=" + slotIds.size() + ",cancelled=" + cancelled);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("leaveId", leaveId);
        result.put("closedSlots", slotIds.size());
        result.put("cancelledBookings", cancelled);
        result.put("affected", affected);
        log.info("教练请假批准 leaveId={} 关闭时段 {} 个，取消预约 {} 笔", leaveId, slotIds.size(), cancelled);
        return result;
    }

    public CoachLeave reject(Long leaveId, String reason, Long operatorId) {
        CoachLeave leave = require(leaveId);
        if (!"PENDING".equals(leave.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批");
        }
        leaveMapper.update(null, new UpdateWrapper<CoachLeave>()
                .eq("id", leaveId)
                .set("status", "REJECTED")
                .set("reject_reason", reason == null || reason.isBlank() ? "店长驳回" : reason)
                .set("approved_by", operatorId)
                .set("approved_at", timeService.now()));
        auditService.record(operatorId, "COACH_LEAVE_REJECT", "coach_leave", leaveId, "reason=" + reason);
        return leaveMapper.selectById(leaveId);
    }

    /** 供预约/发布时段校验：该教练在该日期是否已批准请假。 */
    public boolean onLeave(Long coachId, LocalDate date) {
        Long n = leaveMapper.selectCount(new QueryWrapper<CoachLeave>()
                .eq("coach_id", coachId)
                .eq("status", "APPROVED")
                .le("start_date", date)
                .ge("end_date", date));
        return n != null && n > 0;
    }

    private CoachLeave require(Long leaveId) {
        CoachLeave leave = leaveMapper.selectById(leaveId);
        if (leave == null) {
            throw new BizException(40400, "请假申请不存在");
        }
        return leave;
    }

    private String coachName(Long coachId) {
        Coach coach = coachMapper.selectById(coachId);
        return coach == null ? ("#" + coachId) : coach.getName();
    }
}
