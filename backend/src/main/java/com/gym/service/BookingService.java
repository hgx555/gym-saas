package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.Booking;
import com.gym.entity.CoachSlot;
import com.gym.entity.FreezeRequest;
import com.gym.mapper.BookingMapper;
import com.gym.mapper.CoachSlotMapper;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 预约与取消（UNIT-09，REQ-F-011～016）。
 *
 * 预约：占用时段 + 扣 1 课时，同一事务。
 * 取消：距开课 > 2 小时退课时；≤ 2 小时不退；已开课不可取消（假设 A5）。
 */
@Service
public class BookingService {

    /** 免费取消界限（小时），取自 sys_config.BOOKING.CANCEL_FREE_HOURS，默认 2 */
    private final BookingMapper bookingMapper;
    private final CoachSlotMapper slotMapper;
    private final CreditService creditService;
    private final SysConfigService configService;
    private final TimeService timeService;
    private final CommissionService commissionService;
    private final com.gym.mapper.FreezeRequestMapper freezeMapper;
    private final com.gym.mapper.CoachLeaveMapper coachLeaveMapper;
    private final com.gym.mapper.StoreClosureMapper storeClosureMapper;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BookingService.class);

    public BookingService(BookingMapper bookingMapper, CoachSlotMapper slotMapper,
                          CreditService creditService, SysConfigService configService,
                          TimeService timeService, CommissionService commissionService,
                          com.gym.mapper.FreezeRequestMapper freezeMapper,
                          com.gym.mapper.CoachLeaveMapper coachLeaveMapper,
                          com.gym.mapper.StoreClosureMapper storeClosureMapper) {
        this.bookingMapper = bookingMapper;
        this.slotMapper = slotMapper;
        this.creditService = creditService;
        this.configService = configService;
        this.timeService = timeService;
        this.commissionService = commissionService;
        this.freezeMapper = freezeMapper;
        this.coachLeaveMapper = coachLeaveMapper;
        this.storeClosureMapper = storeClosureMapper;
    }

    @Transactional
    public Booking book(Long memberId, Long slotId) {
        // REQ-F-020/023：冻结期间禁止预约（冻结只顺延到期日、不改卡状态，按区间判断）
        java.time.LocalDate today = timeService.today();
        Long frozen = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", memberId)
                .eq("status", "APPROVED")
                .le("start_date", today)
                .ge("end_date", today));
        if (frozen != null && frozen > 0) {
            throw new BizException(40900, "会籍冻结中，暂不能预约");
        }

        CoachSlot slot = slotMapper.selectById(slotId);
        if (slot == null) {
            throw new BizException(40400, "时段不存在");
        }
        // 门店停业期间不可预约
        Long closed = storeClosureMapper.selectCount(new QueryWrapper<com.gym.entity.StoreClosure>()
                .eq("status", "ACTIVE")
                .le("start_date", slot.getStartAt().toLocalDate())
                .ge("end_date", slot.getStartAt().toLocalDate()));
        if (closed != null && closed > 0) {
            throw new BizException(40900, "门店停业中，暂停预约");
        }
        // 教练请假期间不可预约
        Long onLeave = coachLeaveMapper.selectCount(new QueryWrapper<com.gym.entity.CoachLeave>()
                .eq("coach_id", slot.getCoachId())
                .eq("status", "APPROVED")
                .le("start_date", slot.getStartAt().toLocalDate())
                .ge("end_date", slot.getStartAt().toLocalDate()));
        if (onLeave != null && onLeave > 0) {
            throw new BizException(40900, "该教练当日请假，该时段不可预约");
        }
        if (!"OPEN".equals(slot.getStatus())) {
            throw new BizException(40900, "该时段不可预约");
        }
        if (slot.getStartAt() == null || !slot.getStartAt().isAfter(timeService.now())) {
            throw new BizException(40900, "该时段已开始或已过期，不能预约");
        }
        int capacity = slot.getCapacity() == null ? 1 : slot.getCapacity();
        int booked = slot.getBooked() == null ? 0 : slot.getBooked();
        if (booked >= capacity) {
            throw new BizException(40900, "该时段已被预约");
        }

        Long duplicated = bookingMapper.selectCount(new QueryWrapper<Booking>()
                .eq("slot_id", slotId)
                .eq("member_id", memberId)
                .in("status", "BOOKED", "COMPLETED"));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(40900, "你已预约该时段");
        }

        if (creditService.balance(memberId) < 1) {
            throw new BizException(40900, "课时不足，无法预约");
        }

        // 占用时段：条件更新，抢不到就失败
        UpdateWrapper<CoachSlot> slotUpdate = new UpdateWrapper<CoachSlot>()
                .eq("id", slotId)
                .eq("booked", booked)
                .set("booked", booked + 1)
                .set("status", booked + 1 >= capacity ? "FULL" : "OPEN");
        int rows = slotMapper.update(null, slotUpdate);
        if (rows == 0) {
            throw new BizException(40900, "该时段刚被约满，请重试");
        }

        Booking booking = new Booking();
        booking.setBookingNo(nextBookingNo());
        booking.setMemberId(memberId);
        booking.setCoachId(slot.getCoachId());
        booking.setSlotId(slotId);
        booking.setStatus("BOOKED");
        booking.setClassStartAt(slot.getStartAt());
        booking.setCreditsUsed(1);
        booking.setBookedAt(timeService.now());

        try {
            bookingMapper.insert(booking);
        } catch (DuplicateKeyException e) {
            throw new BizException(40900, "你已预约该时段");
        }

        creditService.change(memberId, booking.getId(), -1, "BOOKING", "预约时段 " + slotId);
        return booking;
    }

    @Transactional
    public Map<String, Object> cancel(Long bookingId, String note, Long actorMemberId) {
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null) {
            throw new BizException(40400, "预约不存在");
        }
        if (actorMemberId != null && !actorMemberId.equals(booking.getMemberId())) {
            throw new BizException(40300, "无权取消他人的预约");
        }
        if (!"BOOKED".equals(booking.getStatus())) {
            throw new BizException(40900, "该预约当前状态不可取消");
        }

        LocalDateTime now = timeService.now();
        long minutes = Duration.between(now, booking.getClassStartAt()).toMinutes();
        if (minutes <= 0) {
            throw new BizException(40900, "已开课，不能取消");
        }
        int freeHours = configService.getInt("BOOKING.CANCEL_FREE_HOURS", 2);
        boolean refund = minutes > freeHours * 60L;

        UpdateWrapper<Booking> update = new UpdateWrapper<Booking>()
                .eq("id", bookingId)
                .eq("status", "BOOKED")
                .set("status", "CANCELLED")
                .set("cancelled_at", now)
                .set("cancel_note", note);
        int rows = bookingMapper.update(null, update);
        if (rows == 0) {
            throw new BizException(40900, "该预约已被处理");
        }

        // 释放时段
        slotMapper.update(null, new UpdateWrapper<CoachSlot>()
                .eq("id", booking.getSlotId())
                .gt("booked", 0)
                .setSql("booked = booked - 1")
                .set("status", "OPEN"));

        if (refund) {
            creditService.change(booking.getMemberId(), bookingId, 1, "CANCEL_REFUND",
                    "开课前 " + minutes / 60 + " 小时取消，退还课时");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bookingId", bookingId);
        result.put("hoursBeforeClass", Math.round(minutes / 6.0) / 10.0);
        result.put("refunded", refund);
        result.put("creditBalance", creditService.balance(booking.getMemberId()));
        return result;
    }

    @Transactional
    public Booking complete(Long bookingId, Long actorCoachId) {
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null) {
            throw new BizException(40400, "预约不存在");
        }
        // 归属校验：教练只能确认自己的课（店长不受限，actorCoachId 为 null）
        if (actorCoachId != null && !actorCoachId.equals(booking.getCoachId())) {
            throw new BizException(40300, "只能确认自己的课程");
        }
        int rows = bookingMapper.update(null, new UpdateWrapper<Booking>()
                .eq("id", bookingId)
                .eq("status", "BOOKED")
                .set("status", "COMPLETED"));
        if (rows == 0) {
            throw new BizException(40900, "该预约当前状态不可确认上课");
        }
        Booking completed = bookingMapper.selectById(bookingId);

        // 上课提成：云端计算，失败只告警，不阻塞上课确认
        try {
            commissionService.recordTeaching(completed);
        } catch (RuntimeException e) {
            log.warn("上课提成计算失败 bookingId={}：{}", bookingId, e.getMessage());
        }
        return completed;
    }

    public List<Booking> list(Long memberId, Long coachId) {
        QueryWrapper<Booking> qw = new QueryWrapper<>();
        if (memberId != null) {
            qw.eq("member_id", memberId);
        }
        if (coachId != null) {
            qw.eq("coach_id", coachId);
        }
        qw.orderByDesc("id").last("limit 50");
        return bookingMapper.selectList(qw);
    }

    /**
     * 开课后仍未确认的预约置 NO_SHOW（REQ-F-016）。
     *
     * 每 10 分钟扫一次，避免把写库塞进 GET /bookings（读接口不应该有副作用）。
     * 条件更新带 status='BOOKED'，并发重复执行也只会成功一次。
     */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 */10 * * * ?")
    public void settleNoShow() {
        java.time.LocalDateTime now = timeService.now();
        List<Booking> stale = bookingMapper.selectList(new QueryWrapper<Booking>()
                .eq("status", "BOOKED")
                .lt("class_start_at", now)
                .last("limit 200"));
        int changed = 0;
        for (Booking b : stale) {
            int rows = bookingMapper.update(null,
                    new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Booking>()
                            .eq("id", b.getId()).eq("status", "BOOKED").set("status", "NO_SHOW"));
            changed += rows;
        }
        if (changed > 0) {
            log.info("爽约结算：{} 条预约置为 NO_SHOW", changed);
        }
    }

    private String nextBookingNo() {
        Long n = bookingMapper.selectCount(null);
        return String.format("BK%04d", (n == null ? 0 : n) + 1);
    }
}
