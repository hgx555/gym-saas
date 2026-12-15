package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.dto.AttendanceSettleRequest;
import com.gym.entity.Booking;
import com.gym.entity.Coach;
import com.gym.entity.CoachSlot;
import com.gym.entity.Commission;
import com.gym.entity.Member;
import com.gym.mapper.BookingMapper;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.CoachSlotMapper;
import com.gym.mapper.MemberMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 上课确认与到课记录（扩展）。
 *
 * 建模：
 * - coach_slot = 一个班次；
 * - booking = 一个学员在这个班次的预约/到课记录。
 *
 * 结算规则：
 * - 教练到课：逐个学员 COMPLETED / NO_SHOW，学员未到不退课时；
 * - 教练原因/不可抗力：整班 COACH_CANCELLED / FORCE_CANCELLED，每人退课时；
 * - 只有教练本人能确认学员到课；前台/店长可登记教练未到/不可抗力；
 * - 上课提成按班次记一次，且至少 1 名学员到课。
 */
@Service
public class AttendanceService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceService.class);
    private static final Set<String> CANCEL_REASONS = Set.of("COACH_ABSENT", "FORCE_MAJEURE");
    private static final Set<String> SETTLEABLE = Set.of("PENDING", "PENDING_REVIEW");
    private static final String SESSION_COACH_ABSENT = "COACH_ABSENT";
    private static final String SESSION_FORCE_CANCELLED = "FORCE_CANCELLED";

    private final CoachSlotMapper slotMapper;
    private final BookingMapper bookingMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final CreditService creditService;
    private final CommissionService commissionService;
    private final AuditService auditService;
    private final SysConfigService configService;
    private final TimeService timeService;

    public AttendanceService(CoachSlotMapper slotMapper, BookingMapper bookingMapper,
                             MemberMapper memberMapper, CoachMapper coachMapper,
                             CreditService creditService, CommissionService commissionService,
                             AuditService auditService, SysConfigService configService,
                             TimeService timeService) {
        this.slotMapper = slotMapper;
        this.bookingMapper = bookingMapper;
        this.memberMapper = memberMapper;
        this.coachMapper = coachMapper;
        this.creditService = creditService;
        this.commissionService = commissionService;
        this.auditService = auditService;
        this.configService = configService;
        this.timeService = timeService;
    }

    /** 教练端/前台查看某班次名单。 */
    public Map<String, Object> roster(Long slotId, Long actorCoachId) {
        CoachSlot slot = requireSlot(slotId);
        if (actorCoachId != null && !actorCoachId.equals(slot.getCoachId())) {
            throw new BizException(40300, "只能查看自己的课程");
        }
        Coach coach = coachMapper.selectById(slot.getCoachId());
        List<Booking> bookings = bookingMapper.selectList(new QueryWrapper<Booking>()
                .eq("slot_id", slotId).orderByAsc("id"));
        Map<Long, Member> members = members(bookings.stream()
                .map(Booking::getMemberId).toList());

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Booking booking : bookings) {
            Member member = members.get(booking.getMemberId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("bookingId", booking.getId());
            row.put("bookingNo", booking.getBookingNo());
            row.put("memberId", booking.getMemberId());
            row.put("memberNo", member == null ? null : member.getMemberNo());
            row.put("memberName", member == null ? "未知会员" : member.getName());
            row.put("status", booking.getStatus());
            row.put("creditsUsed", booking.getCreditsUsed());
            row.put("refunded", booking.getRefunded());
            row.put("settledAt", booking.getSettledAt());
            row.put("settleNote", booking.getSettleNote());
            rows.add(row);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("slot", slot);
        data.put("coachName", coach == null ? "未知教练" : coach.getName());
        data.put("bookings", rows);
        data.put("canSettle", SETTLEABLE.contains(slot.getAttendanceStatus()));
        return data;
    }

    /**
     * 整班结算。
     *
     * @param actorRole     COACH / RECEPTION / MANAGER
     * @param actorCoachId  教练角色时必传，用于归属校验
     * @param operatorId    当前登录 sys_user.id，写审计与确认人
     */
    @Transactional
    public Map<String, Object> settle(Long slotId, AttendanceSettleRequest req,
                                      Long operatorId, String actorRole, Long actorCoachId) {
        CoachSlot slot = requireSlot(slotId);
        if ("COACH".equals(actorRole)) {
            if (actorCoachId == null || !actorCoachId.equals(slot.getCoachId())) {
                throw new BizException(40300, "只能确认自己的课程");
            }
        }
        boolean coachPresent = Boolean.TRUE.equals(req.getCoachPresent());
        if (coachPresent && !"COACH".equals(actorRole)) {
            throw new BizException(40300, "只有授课教练可以确认学员到课");
        }
        if (!SETTLEABLE.contains(slot.getAttendanceStatus())) {
            throw new BizException(40900, "该课程已结算或已取消，不能重复操作");
        }

        String note = normalizeNote(req.getNote());
        LocalDateTime now = timeService.now();
        List<Booking> booked = bookingMapper.selectList(new QueryWrapper<Booking>()
                .eq("slot_id", slotId).eq("status", "BOOKED").orderByAsc("id"));

        if (!coachPresent) {
            return settleCancelled(slot, booked, req, note, now, operatorId);
        }
        return settlePresent(slot, booked, req, note, now, operatorId);
    }

    private Map<String, Object> settlePresent(CoachSlot slot, List<Booking> booked,
                                              AttendanceSettleRequest req, String note,
                                              LocalDateTime now, Long operatorId) {
        Map<Long, Boolean> choices = new HashMap<>();
        if (req.getStudents() != null) {
            for (AttendanceSettleRequest.StudentAttendance student : req.getStudents()) {
                if (student.getBookingId() == null || student.getAttended() == null) {
                    throw new BizException(40000, "学员到课信息不完整");
                }
                if (choices.put(student.getBookingId(), student.getAttended()) != null) {
                    throw new BizException(40000, "同一学员不能重复提交");
                }
            }
        }
        Set<Long> expected = booked.stream().map(Booking::getId).collect(Collectors.toSet());
        if (!choices.keySet().equals(expected)) {
            throw new BizException(40000, "请确认该班次全部待上课学员的到课情况");
        }

        closeSlot(slot.getId(), "SETTLED", note, now, operatorId);

        int attended = 0;
        int noShow = 0;
        Booking representative = null;
        for (Booking booking : booked) {
            boolean present = Boolean.TRUE.equals(choices.get(booking.getId()));
            String status = present ? "COMPLETED" : "NO_SHOW";
            int rows = bookingMapper.update(null, new UpdateWrapper<Booking>()
                    .eq("id", booking.getId())
                    .eq("status", "BOOKED")
                    .set("status", status)
                    .set("refunded", 0)
                    .set("settled_at", now)
                    .set("settle_note", note));
            if (rows == 0) {
                throw new BizException(40900, "学员预约状态刚被修改，请刷新后重试");
            }
            if (present) {
                attended++;
                if (representative == null) {
                    representative = booking;
                }
            } else {
                noShow++;
            }
        }

        Commission commission = null;
        if (attended > 0) {
            try {
                commission = commissionService.recordTeachingSession(slot, representative);
            } catch (RuntimeException e) {
                // 提成云端失败不能影响到课确认，与原有逻辑保持一致
                log.warn("班次上课提成计算失败 slotId={}：{}", slot.getId(), e.getMessage());
            }
        }

        auditService.record(operatorId, "ATTENDANCE_SETTLED", "coach_slot", slot.getId(),
                "slotId=" + slot.getId() + ",attended=" + attended
                        + ",noShow=" + noShow + ",note=" + note);

        Map<String, Object> result = result(slot.getId(), "SETTLED", note, now, operatorId);
        result.put("attendedCount", attended);
        result.put("noShowCount", noShow);
        result.put("refundedCount", 0);
        result.put("teachingCommission", commission == null ? null : commission.getAmount());
        return result;
    }

    private Map<String, Object> settleCancelled(CoachSlot slot, List<Booking> booked,
                                                AttendanceSettleRequest req, String note,
                                                LocalDateTime now, Long operatorId) {
        String reason = req.getCancelReason() == null ? null : req.getCancelReason().trim().toUpperCase();
        if (reason == null || !CANCEL_REASONS.contains(reason)) {
            throw new BizException(40000, "请选择教练原因或不可抗力原因");
        }
        boolean coachReason = "COACH_ABSENT".equals(reason);
        String sessionStatus = coachReason ? SESSION_COACH_ABSENT : SESSION_FORCE_CANCELLED;
        String bookingStatus = coachReason ? "COACH_CANCELLED" : "FORCE_CANCELLED";
        String creditReason = coachReason ? "COACH_CANCEL_REFUND" : "FORCE_MAJEURE_REFUND";
        String defaultNote = coachReason ? "教练原因取消" : "不可抗力取消";
        String finalNote = note == null ? defaultNote : note;

        closeSlot(slot.getId(), sessionStatus, finalNote, now, operatorId);

        int refunded = 0;
        for (Booking booking : booked) {
            int rows = bookingMapper.update(null, new UpdateWrapper<Booking>()
                    .eq("id", booking.getId())
                    .eq("status", "BOOKED")
                    .set("status", bookingStatus)
                    .set("refunded", 1)
                    .set("settled_at", now)
                    .set("settle_note", finalNote)
                    .set("cancelled_at", now)
                    .set("cancel_note", finalNote));
            if (rows == 0) {
                continue;
            }
            int credits = booking.getCreditsUsed() == null ? 1 : booking.getCreditsUsed();
            if (credits > 0) {
                creditService.change(booking.getMemberId(), booking.getId(), credits,
                        creditReason, finalNote);
                refunded++;
            }
        }

        String action = coachReason ? "ATTENDANCE_COACH_ABSENT" : "ATTENDANCE_FORCE_CANCEL";
        auditService.record(operatorId, action, "coach_slot", slot.getId(),
                "slotId=" + slot.getId() + ",reason=" + reason
                        + ",refunded=" + refunded + ",note=" + finalNote);

        Map<String, Object> result = result(slot.getId(), sessionStatus, finalNote, now, operatorId);
        result.put("attendedCount", 0);
        result.put("noShowCount", 0);
        result.put("refundedCount", refunded);
        return result;
    }

    private void closeSlot(Long slotId, String attendanceStatus, String note,
                           LocalDateTime now, Long operatorId) {
        int rows = slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                .eq("id", slotId)
                .in("attendance_status", "PENDING", "PENDING_REVIEW")
                .set("attendance_status", attendanceStatus)
                .set("attendance_settled_at", now)
                .set("attendance_settled_by", operatorId)
                .set("attendance_note", note)
                .set("status", "CLOSED"));
        if (rows == 0) {
            throw new BizException(40900, "该课程已被处理，请刷新后重试");
        }
    }

    private Map<String, Object> result(Long slotId, String status, String note,
                                       LocalDateTime now, Long operatorId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("slotId", slotId);
        result.put("attendanceStatus", status);
        result.put("attendanceNote", note);
        result.put("attendanceSettledAt", now);
        result.put("attendanceSettledBy", operatorId);
        return result;
    }

    /** 查询到课记录：前台/店长全部，教练本人，会员本人。 */
    public Map<String, Object> records(String fromText, String toText, Long memberId,
                                       Long coachId, String status) {
        LocalDate[] range = parseRange(fromText, toText);
        LocalDate from = range[0];
        LocalDate to = range[1];

        QueryWrapper<Booking> qw = new QueryWrapper<Booking>()
                .ge("class_start_at", from.atStartOfDay())
                .lt("class_start_at", to.plusDays(1).atStartOfDay());
        if (memberId != null) {
            qw.eq("member_id", memberId);
        }
        if (coachId != null) {
            qw.eq("coach_id", coachId);
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            qw.eq("status", status.trim().toUpperCase());
        }
        qw.orderByDesc("class_start_at").orderByDesc("id").last("limit 500");
        List<Booking> bookings = bookingMapper.selectList(qw);

        Map<Long, CoachSlot> slots = slots(bookings.stream().map(Booking::getSlotId).toList());
        Map<Long, Member> members = members(bookings.stream().map(Booking::getMemberId).toList());
        Map<Long, Coach> coaches = coaches(bookings.stream().map(Booking::getCoachId).toList());

        List<Map<String, Object>> rows = new ArrayList<>();
        int completed = 0;
        int noShow = 0;
        int cancelled = 0;
        int refunded = 0;
        for (Booking booking : bookings) {
            CoachSlot slot = slots.get(booking.getSlotId());
            Member member = members.get(booking.getMemberId());
            Coach coach = coaches.get(booking.getCoachId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("bookingId", booking.getId());
            row.put("bookingNo", booking.getBookingNo());
            row.put("slotId", booking.getSlotId());
            row.put("classStartAt", booking.getClassStartAt());
            row.put("classEndAt", slot == null ? null : slot.getEndAt());
            row.put("coachId", booking.getCoachId());
            row.put("coachName", coach == null ? "未知教练" : coach.getName());
            row.put("memberId", booking.getMemberId());
            row.put("memberNo", member == null ? null : member.getMemberNo());
            row.put("memberName", member == null ? "未知会员" : member.getName());
            row.put("status", booking.getStatus());
            row.put("sessionStatus", slot == null ? null : slot.getAttendanceStatus());
            row.put("sessionNote", slot == null ? null : slot.getAttendanceNote());
            row.put("creditsUsed", booking.getCreditsUsed());
            row.put("refunded", booking.getRefunded());
            row.put("settledAt", booking.getSettledAt());
            row.put("settleNote", booking.getSettleNote());
            row.put("cancelNote", booking.getCancelNote());
            rows.add(row);

            if ("COMPLETED".equals(booking.getStatus())) {
                completed++;
            } else if ("NO_SHOW".equals(booking.getStatus())) {
                noShow++;
            } else if ("COACH_CANCELLED".equals(booking.getStatus())
                    || "FORCE_CANCELLED".equals(booking.getStatus())
                    || "CANCELLED".equals(booking.getStatus())) {
                cancelled++;
            }
            if (booking.getRefunded() != null && booking.getRefunded() > 0) {
                refunded++;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total", bookings.size());
        summary.put("completed", completed);
        summary.put("noShow", noShow);
        summary.put("cancelled", cancelled);
        summary.put("refunded", refunded);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", from.toString());
        data.put("to", to.toString());
        data.put("summary", summary);
        data.put("records", rows);
        return data;
    }

    /** 前台待处理班次：已开始但尚未确认，且仍有待上课学员。 */
    public List<Map<String, Object>> pending() {
        LocalDateTime now = timeService.now();
        List<CoachSlot> slots = slotMapper.selectList(new QueryWrapper<CoachSlot>()
                .in("attendance_status", "PENDING", "PENDING_REVIEW")
                .lt("start_at", now)
                .ne("status", "CLOSED")
                .orderByDesc("start_at")
                .last("limit 100"));
        Map<Long, Coach> coaches = coaches(slots.stream().map(CoachSlot::getCoachId).toList());
        List<Map<String, Object>> list = new ArrayList<>();
        for (CoachSlot slot : slots) {
            Long booked = bookingMapper.selectCount(new QueryWrapper<Booking>()
                    .eq("slot_id", slot.getId()).eq("status", "BOOKED"));
            if (booked == null || booked == 0) {
                continue;
            }
            Coach coach = coaches.get(slot.getCoachId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("slotId", slot.getId());
            item.put("startAt", slot.getStartAt());
            item.put("endAt", slot.getEndAt());
            item.put("coachId", slot.getCoachId());
            item.put("coachName", coach == null ? "未知教练" : coach.getName());
            item.put("attendanceStatus", slot.getAttendanceStatus());
            item.put("bookedCount", booked);
            list.add(item);
        }
        return list;
    }

    /**
     * 超时未确认：超过宽限期仍未结算的班次，按 REQ-F-016 由系统自动置学员 NO_SHOW。
     *
     * 宽限期（ATTENDANCE.REVIEW_GRACE_MINUTES，默认 120 分钟）内教练或前台仍可人工结算
     * （到课/缺席/教练缺席整班退课时）；超过宽限期则自动判爽约，不退课时、不计提成。
     */
    @Scheduled(cron = "0 */10 * * * ?")
    public void markOverdueSessions() {
        int graceMinutes = configService.getInt("ATTENDANCE.REVIEW_GRACE_MINUTES", 120);
        LocalDateTime threshold = timeService.now().minusMinutes(graceMinutes);
        List<CoachSlot> overdue = slotMapper.selectList(new QueryWrapper<CoachSlot>()
                .in("attendance_status", "PENDING", "PENDING_REVIEW")
                .lt("end_at", threshold)
                .ne("status", "CLOSED")
                .last("limit 200"));
        int changed = 0;
        int autoNoShow = 0;
        for (CoachSlot slot : overdue) {
            List<Booking> bookings = bookingMapper.selectList(new QueryWrapper<Booking>()
                    .eq("slot_id", slot.getId()).eq("status", "BOOKED"));
            if (bookings.isEmpty()) {
                continue;
            }
            for (Booking booking : bookings) {
                int rows = bookingMapper.update(null, new UpdateWrapper<Booking>()
                        .eq("id", booking.getId())
                        .eq("status", "BOOKED")
                        .set("status", "NO_SHOW")
                        .set("refunded", 0)
                        .set("settled_at", timeService.now())
                        .set("settle_note", "超时未确认，系统自动置爽约"));
                autoNoShow += rows;
            }
            changed += slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                    .eq("id", slot.getId())
                    .in("attendance_status", "PENDING", "PENDING_REVIEW")
                    .set("attendance_status", "SETTLED")
                    .set("attendance_settled_at", timeService.now())
                    .set("attendance_note", "超时未确认，系统自动置爽约")
                    .set("status", "CLOSED"));
        }
        if (changed > 0 || autoNoShow > 0) {
            log.info("超时未确认课程：{} 个班次自动结算，{} 条预约自动置 NO_SHOW", changed, autoNoShow);
        }
    }

    private CoachSlot requireSlot(Long slotId) {
        CoachSlot slot = slotMapper.selectById(slotId);
        if (slot == null) {
            throw new BizException(40400, "课程时段不存在");
        }
        return slot;
    }

    private String normalizeNote(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String note = raw.trim();
        if (note.length() > 200) {
            throw new BizException(40000, "备注不能超过 200 个字符");
        }
        return note;
    }

    private LocalDate[] parseRange(String fromText, String toText) {
        LocalDate today = timeService.today();
        LocalDate from = parseDate(fromText, "开始日期", today);
        LocalDate to = parseDate(toText, "结束日期", today);
        if (from.isAfter(to)) {
            throw new BizException(40000, "开始日期不能晚于结束日期");
        }
        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw new BizException(40000, "单次最多查询 366 天");
        }
        return new LocalDate[]{from, to};
    }

    private LocalDate parseDate(String text, String label, LocalDate fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(40000, label + "格式应为 yyyy-MM-dd");
        }
    }

    private Map<Long, Member> members(Collection<Long> ids) {
        Set<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return Map.of();
        }
        return memberMapper.selectBatchIds(clean).stream()
                .collect(Collectors.toMap(Member::getId, Function.identity()));
    }

    private Map<Long, Coach> coaches(Collection<Long> ids) {
        Set<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return Map.of();
        }
        return coachMapper.selectBatchIds(clean).stream()
                .collect(Collectors.toMap(Coach::getId, Function.identity()));
    }

    private Map<Long, CoachSlot> slots(Collection<Long> ids) {
        Set<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return Map.of();
        }
        return slotMapper.selectBatchIds(clean).stream()
                .collect(Collectors.toMap(CoachSlot::getId, Function.identity()));
    }

    private Set<Long> cleanIds(Collection<Long> ids) {
        return new HashSet<>(ids).stream().filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
