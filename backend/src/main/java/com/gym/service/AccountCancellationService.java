package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.dto.AttendanceSettleRequest;
import com.gym.entity.AssessmentAttachment;
import com.gym.entity.BalanceLedger;
import com.gym.entity.Booking;
import com.gym.entity.CardRefund;
import com.gym.entity.Coach;
import com.gym.entity.CoachLeave;
import com.gym.entity.CoachSlot;
import com.gym.entity.FitnessAssessment;
import com.gym.entity.FreezeRequest;
import com.gym.entity.Member;
import com.gym.entity.MemberCard;
import com.gym.entity.MemberNotice;
import com.gym.entity.SysUser;
import com.gym.mapper.AssessmentAttachmentMapper;
import com.gym.mapper.BalanceLedgerMapper;
import com.gym.mapper.BizReminderMapper;
import com.gym.mapper.BookingMapper;
import com.gym.mapper.CardRefundMapper;
import com.gym.mapper.CoachLeaveMapper;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.CoachNoticeMapper;
import com.gym.mapper.CoachSlotMapper;
import com.gym.mapper.FitnessAssessmentMapper;
import com.gym.mapper.FreezeRequestMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.MemberNoticeMapper;
import com.gym.mapper.SysUserMapper;
import com.gym.storage.AttachmentStorage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会员/教练账号注销（扩展）。
 *
 * 原则：个人身份清除，未来业务终止；历史财务、上课、提成、工资和审计记录匿名保留。
 * 店长与前台账号不支持注销，由控制器 @RequireRole 限制。
 */
@Service
public class AccountCancellationService {

    private static final Logger log = LoggerFactory.getLogger(AccountCancellationService.class);

    private final SysUserMapper userMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final MemberCardMapper cardMapper;
    private final BalanceLedgerMapper balanceLedgerMapper;
    private final BookingMapper bookingMapper;
    private final CoachSlotMapper slotMapper;
    private final CardRefundMapper refundMapper;
    private final FreezeRequestMapper freezeMapper;
    private final FitnessAssessmentMapper assessmentMapper;
    private final AssessmentAttachmentMapper attachmentMapper;
    private final MemberNoticeMapper memberNoticeMapper;
    private final BizReminderMapper reminderMapper;
    private final CoachNoticeMapper coachNoticeMapper;
    private final CoachLeaveMapper coachLeaveMapper;
    private final CreditService creditService;
    private final AttendanceService attendanceService;
    private final AuditService auditService;
    private final TimeService timeService;
    private final PasswordEncoder passwordEncoder;
    private final AttachmentStorage storage;

    public AccountCancellationService(SysUserMapper userMapper, MemberMapper memberMapper,
                                      CoachMapper coachMapper, MemberCardMapper cardMapper,
                                      BalanceLedgerMapper balanceLedgerMapper,
                                      BookingMapper bookingMapper, CoachSlotMapper slotMapper,
                                      CardRefundMapper refundMapper,
                                      FreezeRequestMapper freezeMapper,
                                      FitnessAssessmentMapper assessmentMapper,
                                      AssessmentAttachmentMapper attachmentMapper,
                                      MemberNoticeMapper memberNoticeMapper,
                                      BizReminderMapper reminderMapper,
                                      CoachNoticeMapper coachNoticeMapper,
                                      CoachLeaveMapper coachLeaveMapper,
                                      CreditService creditService,
                                      AttendanceService attendanceService,
                                      AuditService auditService,
                                      TimeService timeService,
                                      PasswordEncoder passwordEncoder,
                                      AttachmentStorage storage) {
        this.userMapper = userMapper;
        this.memberMapper = memberMapper;
        this.coachMapper = coachMapper;
        this.cardMapper = cardMapper;
        this.balanceLedgerMapper = balanceLedgerMapper;
        this.bookingMapper = bookingMapper;
        this.slotMapper = slotMapper;
        this.refundMapper = refundMapper;
        this.freezeMapper = freezeMapper;
        this.assessmentMapper = assessmentMapper;
        this.attachmentMapper = attachmentMapper;
        this.memberNoticeMapper = memberNoticeMapper;
        this.reminderMapper = reminderMapper;
        this.coachNoticeMapper = coachNoticeMapper;
        this.coachLeaveMapper = coachLeaveMapper;
        this.creditService = creditService;
        this.attendanceService = attendanceService;
        this.auditService = auditService;
        this.timeService = timeService;
        this.passwordEncoder = passwordEncoder;
        this.storage = storage;
    }

    /** 注销前预览：返回会给用户看的统计信息与是否可以注销。 */
    public Map<String, Object> preview(Long userId) {
        SysUser user = requireUser(userId);
        if ("MEMBER".equals(user.getRole())) {
            return memberPreview(userId);
        }
        if ("COACH".equals(user.getRole())) {
            return coachPreview(userId);
        }
        throw new BizException(40300, "店长和前台账号暂不支持注销");
    }

    private Map<String, Object> memberPreview(Long userId) {
        Member member = memberByUser(userId);
        List<MemberCard> cards = cancellableCards(member.getId());
        int credits = creditService.balance(member.getId());
        Long pendingBookings = bookingMapper.selectCount(new QueryWrapper<Booking>()
                .eq("member_id", member.getId()).eq("status", "BOOKED"));
        Long pendingFreezes = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", member.getId()).eq("status", "PENDING"));
        Long pendingRefunds = refundMapper.selectCount(new QueryWrapper<CardRefund>()
                .eq("member_id", member.getId()).eq("status", "PENDING"));
        Long assessments = assessmentMapper.selectCount(new QueryWrapper<FitnessAssessment>()
                .eq("member_id", member.getId()));

        List<Map<String, Object>> cardList = new ArrayList<>();
        for (MemberCard card : cards) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("cardNo", card.getCardNo());
            item.put("category", card.getCategory());
            item.put("status", card.getStatus());
            item.put("balance", card.getBalance() == null ? null : card.getBalance().toPlainString());
            item.put("remainTimes", card.getRemainTimes());
            item.put("expireDate", card.getExpireDate() == null ? null : card.getExpireDate().toString());
            cardList.add(item);
        }

        boolean canCancel = pendingRefunds == null || pendingRefunds == 0;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("role", "MEMBER");
        data.put("canCancel", canCancel);
        data.put("blockReason", canCancel ? null : "您有正在审批的退卡申请，请处理完成后再注销账号");
        data.put("remainingCredits", credits);
        data.put("activeCardCount", cards.size());
        data.put("activeCards", cardList);
        data.put("pendingBookingCount", pendingBookings == null ? 0 : pendingBookings);
        data.put("pendingFreezeCount", pendingFreezes == null ? 0 : pendingFreezes);
        data.put("pendingRefundCount", pendingRefunds == null ? 0 : pendingRefunds);
        data.put("assessmentCount", assessments == null ? 0 : assessments);
        return data;
    }

    private Map<String, Object> coachPreview(Long userId) {
        Coach coach = coachByUser(userId);
        LocalDateTime now = timeService.now();
        List<CoachSlot> pendingSlots = slotMapper.selectList(new QueryWrapper<CoachSlot>()
                .eq("coach_id", coach.getId())
                .in("attendance_status", "PENDING", "PENDING_REVIEW"));
        int upcomingSlots = 0;
        int upcomingStudents = 0;
        int startedSlots = 0;
        int startedStudents = 0;
        for (CoachSlot slot : pendingSlots) {
            Long booked = bookingMapper.selectCount(new QueryWrapper<Booking>()
                    .eq("slot_id", slot.getId()).eq("status", "BOOKED"));
            if (booked == null || booked == 0) {
                continue;
            }
            if (slot.getStartAt() != null && slot.getStartAt().isAfter(now)) {
                upcomingSlots++;
                upcomingStudents += booked;
            } else {
                startedSlots++;
                startedStudents += booked;
            }
        }
        Long pendingLeaves = coachLeaveMapper.selectCount(new QueryWrapper<CoachLeave>()
                .eq("coach_id", coach.getId()).eq("status", "PENDING"));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("role", "COACH");
        data.put("canCancel", true);
        data.put("blockReason", null);
        data.put("upcomingSlotCount", upcomingSlots);
        data.put("upcomingStudentCount", upcomingStudents);
        data.put("startedUnconfirmedSlotCount", startedSlots);
        data.put("startedUnconfirmedStudentCount", startedStudents);
        data.put("pendingLeaveCount", pendingLeaves == null ? 0 : pendingLeaves);
        return data;
    }

    @Transactional
    public Map<String, Object> cancel(Long userId) {
        SysUser user = requireUser(userId);
        if ("MEMBER".equals(user.getRole())) {
            return cancelMember(userId);
        }
        if ("COACH".equals(user.getRole())) {
            return cancelCoach(userId);
        }
        throw new BizException(40300, "店长和前台账号暂不支持注销");
    }

    private Map<String, Object> cancelMember(Long userId) {
        Member member = memberByUser(userId);
        Long pendingRefunds = refundMapper.selectCount(new QueryWrapper<CardRefund>()
                .eq("member_id", member.getId()).eq("status", "PENDING"));
        if (pendingRefunds != null && pendingRefunds > 0) {
            throw new BizException(40900, "您有正在审批的退卡申请，请处理完成后再注销账号");
        }
        LocalDateTime now = timeService.now();

        // 1) 取消所有待上课预约（账号作废，不再单独退课时；剩余课时统一作废）
        int cancelledBookings = cancelMemberBookings(member.getId(), now);

        // 2) 会员卡作废：储值卡写一条 FORFEIT 流水，保留原售卡与充值流水
        List<MemberCard> cards = cancellableCards(member.getId());
        int cancelledCards = 0;
        for (MemberCard card : cards) {
            BigDecimal balance = card.getBalance() == null ? BigDecimal.ZERO : card.getBalance();
            if ("VALUE".equals(card.getCategory()) && balance.signum() > 0) {
                BalanceLedger ledger = new BalanceLedger();
                ledger.setMemberCardId(card.getId());
                ledger.setMemberId(member.getId());
                ledger.setChangeAmount(balance.negate().setScale(2, RoundingMode.HALF_UP));
                ledger.setBalanceBefore(balance.setScale(2, RoundingMode.HALF_UP));
                ledger.setBalanceAfter(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
                ledger.setType("FORFEIT");
                ledger.setOperatorId(userId);
                ledger.setRemark("账号注销，卡内余额作废");
                ledger.setIdempotencyKey("cancel-card-" + card.getId());
                ledger.setCreatedAt(now);
                balanceLedgerMapper.insert(ledger);
            }
            UpdateWrapper<MemberCard> update = new UpdateWrapper<MemberCard>()
                    .eq("id", card.getId())
                    .set("status", "CANCELLED")
                    .setSql("version = version + 1");
            if (card.getBalance() != null) {
                update.set("balance", BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            }
            if (card.getRemainTimes() != null) {
                update.set("remain_times", 0);
            }
            cardMapper.update(null, update);
            cancelledCards++;
        }

        // 3) 剩余课时作废（写一条负流水，余额归零）
        int credits = creditService.balance(member.getId());
        if (credits > 0) {
            creditService.change(member.getId(), null, -credits, "ACCOUNT_CANCELLED",
                    "账号注销，剩余课时作废");
        }

        // 4) 待审批冻结自动驳回
        freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                .eq("member_id", member.getId())
                .eq("status", "PENDING")
                .set("status", "REJECTED")
                .set("reject_reason", "账号已注销")
                .set("approved_by", userId)
                .set("approved_at", now));

        // 5) 体测档案与附件属于个人健康数据：删除（OBS/本地文件 best-effort）
        int deletedAssessments = deleteMemberAssessments(member.getId());

        // 6) 删除站内通知与业务提醒
        memberNoticeMapper.delete(new QueryWrapper<MemberNotice>().eq("member_id", member.getId()));
        reminderMapper.delete(new QueryWrapper<com.gym.entity.BizReminder>()
                .eq("member_id", member.getId()));

        // 7) 会员档案匿名化：保留 member_id 给历史财务/上课记录关联
        memberMapper.update(null, new UpdateWrapper<Member>()
                .eq("id", member.getId())
                .set("name", "已注销会员")
                .set("phone", null)
                .set("gender", null)
                .set("birthday", null)
                .set("remark", null)
                .set("user_id", null)
                .set("cancelled_at", now));

        anonymizeUser(userId);

        auditService.record(userId, "ACCOUNT_CANCEL", "member", member.getId(),
                "role=MEMBER,cancelledBookings=" + cancelledBookings
                        + ",cancelledCards=" + cancelledCards
                        + ",forfeitedCredits=" + credits
                        + ",deletedAssessments=" + deletedAssessments);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("role", "MEMBER");
        data.put("cancelledAt", now);
        data.put("cancelledBookings", cancelledBookings);
        data.put("cancelledCards", cancelledCards);
        data.put("forfeitedCredits", credits);
        data.put("deletedAssessments", deletedAssessments);
        return data;
    }

    private Map<String, Object> cancelCoach(Long userId) {
        Coach coach = coachByUser(userId);
        LocalDateTime now = timeService.now();
        List<CoachSlot> slots = slotMapper.selectList(new QueryWrapper<CoachSlot>()
                .eq("coach_id", coach.getId())
                .in("attendance_status", "PENDING", "PENDING_REVIEW")
                .orderByAsc("start_at"));
        int cancelledSlots = 0;
        int affectedBookings = 0;
        int notifiedMembers = 0;

        for (CoachSlot slot : slots) {
            List<Booking> booked = bookingMapper.selectList(new QueryWrapper<Booking>()
                    .eq("slot_id", slot.getId()).eq("status", "BOOKED").orderByAsc("id"));
            if (booked.isEmpty()) {
                // 未开始的空时段直接关闭；历史空时段也一并结束避免继续显示待确认
                int rows = slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                        .eq("id", slot.getId())
                        .in("attendance_status", "PENDING", "PENDING_REVIEW")
                        .set("status", "CLOSED")
                        .set("attendance_status", "CANCELLED")
                        .set("attendance_settled_at", now)
                        .set("attendance_settled_by", userId)
                        .set("attendance_note", "教练注销账号"));
                cancelledSlots += rows;
                continue;
            }

            // 未开始课程、以及已开始但未确认的课程，都按“教练原因取消”整班退课时。
            AttendanceSettleRequest req = new AttendanceSettleRequest();
            req.setCoachPresent(false);
            req.setCancelReason("COACH_ABSENT");
            req.setNote("教练注销账号，系统按教练原因取消");
            req.setStudents(List.of());
            attendanceService.settle(slot.getId(), req, userId, "COACH", coach.getId());
            cancelledSlots++;
            affectedBookings += booked.size();

            for (Booking booking : booked) {
                MemberNotice notice = new MemberNotice();
                notice.setMemberId(booking.getMemberId());
                notice.setType("COACH_ACCOUNT_CANCELLED");
                notice.setTitle("课程已取消：教练注销账号");
                notice.setContent("授课教练已注销账号，原定 " + booking.getClassStartAt()
                        + " 的课程已取消，1 课时已退回。");
                notice.setRelatedId(booking.getId());
                notice.setIsRead(0);
                notice.setCreatedAt(now);
                memberNoticeMapper.insert(notice);
                notifiedMembers++;
            }
        }

        int rejectedLeaves = coachLeaveMapper.update(null, new UpdateWrapper<CoachLeave>()
                .eq("coach_id", coach.getId())
                .eq("status", "PENDING")
                .set("status", "REJECTED")
                .set("reject_reason", "账号已注销")
                .set("approved_by", userId)
                .set("approved_at", now));

        coachNoticeMapper.delete(new QueryWrapper<com.gym.entity.CoachNotice>()
                .eq("coach_id", coach.getId()));

        coachMapper.update(null, new UpdateWrapper<Coach>()
                .eq("id", coach.getId())
                .set("name", "已注销教练")
                .set("phone", null)
                .set("user_id", null)
                .set("cancelled_at", now));

        anonymizeUser(userId);

        auditService.record(userId, "ACCOUNT_CANCEL", "coach", coach.getId(),
                "role=COACH,cancelledSlots=" + cancelledSlots
                        + ",affectedBookings=" + affectedBookings
                        + ",notifiedMembers=" + notifiedMembers
                        + ",rejectedLeaves=" + rejectedLeaves);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("role", "COACH");
        data.put("cancelledAt", now);
        data.put("cancelledSlots", cancelledSlots);
        data.put("affectedBookings", affectedBookings);
        data.put("notifiedMembers", notifiedMembers);
        data.put("rejectedLeaves", rejectedLeaves);
        return data;
    }

    private int cancelMemberBookings(Long memberId, LocalDateTime now) {
        List<Booking> bookings = bookingMapper.selectList(new QueryWrapper<Booking>()
                .eq("member_id", memberId).eq("status", "BOOKED"));
        int cancelled = 0;
        for (Booking booking : bookings) {
            int rows = bookingMapper.update(null, new UpdateWrapper<Booking>()
                    .eq("id", booking.getId())
                    .eq("status", "BOOKED")
                    .set("status", "CANCELLED")
                    .set("refunded", 0)
                    .set("cancelled_at", now)
                    .set("settled_at", now)
                    .set("cancel_note", "账号注销，预约取消"));
            if (rows == 0) {
                continue;
            }
            slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                    .eq("id", booking.getSlotId())
                    .gt("booked", 0)
                    .setSql("booked = booked - 1")
                    .setSql("status = CASE WHEN status = 'FULL' THEN 'OPEN' ELSE status END"));
            cancelled++;
        }
        return cancelled;
    }

    private List<MemberCard> cancellableCards(Long memberId) {
        List<MemberCard> cards = cardMapper.selectList(new QueryWrapper<MemberCard>()
                .eq("member_id", memberId).orderByAsc("id"));
        List<MemberCard> result = new ArrayList<>();
        for (MemberCard card : cards) {
            String status = card.getStatus();
            if ("REFUNDED".equals(status) || "CANCELLED".equals(status)) {
                continue;
            }
            boolean activeStatus = "ACTIVE".equals(status) || "FROZEN".equals(status)
                    || "LOST".equals(status);
            boolean hasValue = (card.getBalance() != null && card.getBalance().signum() > 0)
                    || (card.getRemainTimes() != null && card.getRemainTimes() > 0);
            if (activeStatus || hasValue) {
                result.add(card);
            }
        }
        return result;
    }

    private int deleteMemberAssessments(Long memberId) {
        List<FitnessAssessment> assessments = assessmentMapper.selectList(
                new QueryWrapper<FitnessAssessment>().eq("member_id", memberId));
        if (assessments.isEmpty()) {
            return 0;
        }
        List<Long> ids = assessments.stream().map(FitnessAssessment::getId).toList();
        List<AssessmentAttachment> attachments = attachmentMapper.selectList(
                new QueryWrapper<AssessmentAttachment>().in("assessment_id", ids));
        List<String> keys = new ArrayList<>();
        for (FitnessAssessment a : assessments) {
            if (a.getObjectKey() != null && !a.getObjectKey().isBlank()) {
                keys.add(a.getObjectKey());
            }
        }
        for (AssessmentAttachment a : attachments) {
            if (a.getObjectKey() != null && !a.getObjectKey().isBlank()) {
                keys.add(a.getObjectKey());
            }
        }
        attachmentMapper.delete(new QueryWrapper<AssessmentAttachment>().in("assessment_id", ids));
        assessmentMapper.delete(new QueryWrapper<FitnessAssessment>().eq("member_id", memberId));
        for (String key : keys) {
            try {
                storage.delete(key);
            } catch (RuntimeException e) {
                log.warn("注销账号删除附件失败 key={}：{}", key, e.getMessage());
            }
        }
        return assessments.size();
    }

    private void anonymizeUser(Long userId) {
        String randomPassword = passwordEncoder.encode(UUID.randomUUID().toString());
        userMapper.update(null, new UpdateWrapper<SysUser>()
                .eq("id", userId)
                .set("username", "cancelled_" + userId)
                .set("password_hash", randomPassword)
                .set("real_name", "已注销用户")
                .set("phone", null)
                .set("status", 0)
                .set("deleted", 1));
    }

    private SysUser requireUser(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(40100, "用户不存在或已注销");
        }
        return user;
    }

    private Member memberByUser(Long userId) {
        Member member = memberMapper.selectOne(new QueryWrapper<Member>()
                .eq("user_id", userId).isNull("cancelled_at").last("limit 1"));
        if (member == null) {
            throw new BizException(40900, "未找到当前会员档案，可能已注销");
        }
        return member;
    }

    private Coach coachByUser(Long userId) {
        Coach coach = coachMapper.selectOne(new QueryWrapper<Coach>()
                .eq("user_id", userId).isNull("cancelled_at").last("limit 1"));
        if (coach == null) {
            throw new BizException(40900, "未找到当前教练档案，可能已注销");
        }
        return coach;
    }
}
