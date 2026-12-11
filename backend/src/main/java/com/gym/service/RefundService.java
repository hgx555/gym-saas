package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.BalanceLedger;
import com.gym.entity.CardRefund;
import com.gym.entity.MemberCard;
import com.gym.mapper.BalanceLedgerMapper;
import com.gym.mapper.CardRefundMapper;
import com.gym.mapper.CardTypeMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberNoticeMapper;
import com.gym.mapper.BookingMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 退卡/退费（新增功能）。
 *
 * 申请时按卡的类型折算可退金额：储值卡退余额、次卡按「剩余次数 × 单次价」折算。
 * 店长批准后：卡置 REFUNDED、余额/次数清零、写一条 REFUND 余额流水并记审计。
 */
@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private final CardRefundMapper refundMapper;
    private final MemberCardMapper cardMapper;
    private final CardTypeMapper cardTypeMapper;
    private final BalanceLedgerMapper ledgerMapper;
    private final AuditService auditService;
    private final TimeService timeService;
    private final BookingMapper bookingMapper;
    private final MemberNoticeMapper memberNoticeMapper;
    private final CreditService creditService;
    private final com.gym.mapper.FreezeRequestMapper freezeMapper;

    public RefundService(CardRefundMapper refundMapper, MemberCardMapper cardMapper,
                         CardTypeMapper cardTypeMapper,
                         BalanceLedgerMapper ledgerMapper, AuditService auditService,
                         TimeService timeService,
                         BookingMapper bookingMapper, MemberNoticeMapper memberNoticeMapper,
                         CreditService creditService,
                         com.gym.mapper.FreezeRequestMapper freezeMapper) {
        this.refundMapper = refundMapper;
        this.cardMapper = cardMapper;
        this.cardTypeMapper = cardTypeMapper;
        this.ledgerMapper = ledgerMapper;
        this.auditService = auditService;
        this.timeService = timeService;
        this.bookingMapper = bookingMapper;
        this.memberNoticeMapper = memberNoticeMapper;
        this.creditService = creditService;
        this.freezeMapper = freezeMapper;
    }

    /** 会员本人或前台代提退卡申请。 */
    public CardRefund apply(String cardNo, String reason) {
        MemberCard card = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                .eq("card_no", cardNo).last("limit 1"));
        if (card == null) {
            throw new BizException(40400, "卡号不存在");
        }
        if (!"ACTIVE".equals(card.getStatus())) {
            throw new BizException(40900, "卡状态为 " + card.getStatus() + "，不能退卡");
        }
        Long pending = refundMapper.selectCount(new QueryWrapper<CardRefund>()
                .eq("member_card_id", card.getId()).eq("status", "PENDING"));
        if (pending != null && pending > 0) {
            throw new BizException(40900, "该卡已有待审批的退卡申请");
        }
        // 有进行中的冻结时先处理冻结，避免冻结顺延作用在已退的卡上
        Long freezing = freezeMapper.selectCount(new QueryWrapper<com.gym.entity.FreezeRequest>()
                .eq("member_card_id", card.getId())
                .in("status", "PENDING", "APPROVED"));
        if (freezing != null && freezing > 0) {
            throw new BizException(40900, "该卡有进行中的会籍冻结，请先处理冻结再退卡");
        }

        CardRefund refund = new CardRefund();
        refund.setMemberCardId(card.getId());
        refund.setMemberId(card.getMemberId());
        refund.setReason(reason);
        refund.setAppliedAt(timeService.now());
        refund.setStatus("PENDING");

        if ("VALUE".equals(card.getCategory())) {
            BigDecimal amount = card.getBalance() == null ? BigDecimal.ZERO : card.getBalance();
            if (amount.signum() <= 0) {
                throw new BizException(40900, "该卡余额为 0，无需退费");
            }
            refund.setType("BALANCE");
            refund.setRefundAmount(amount.setScale(2, RoundingMode.HALF_UP));
        } else if ("COUNT".equals(card.getCategory())) {
            int times = card.getRemainTimes() == null ? 0 : card.getRemainTimes();
            if (times <= 0) {
                throw new BizException(40900, "该卡剩余次数为 0，无需退费");
            }
            BigDecimal single = card.getSinglePrice() == null ? BigDecimal.ZERO : card.getSinglePrice();
            if (single.signum() <= 0 && card.getCardTypeId() != null) {
                // 卡种没配单次价时，用「售价 ÷ 总次数」折算
                com.gym.entity.CardType type = cardTypeMapper.selectById(card.getCardTypeId());
                if (type != null && type.getPrice() != null && type.getTotalTimes() != null
                        && type.getTotalTimes() > 0) {
                    single = type.getPrice().divide(BigDecimal.valueOf(type.getTotalTimes()),
                            2, RoundingMode.HALF_UP);
                }
            }
            refund.setType("TIMES");
            refund.setRemainTimes(times);
            refund.setRefundAmount(single.multiply(BigDecimal.valueOf(times)).setScale(2, RoundingMode.HALF_UP));
            if (refund.getRefundAmount().signum() <= 0) {
                throw new BizException(40900, "该卡种未配置单次价，无法折算退款金额");
            }
        } else {
            throw new BizException(40900, "期限卡不支持退费（当前类型 " + card.getCategory() + "）");
        }

        refundMapper.insert(refund);
        return refund;
    }

    public List<Map<String, Object>> pending() {
        List<CardRefund> rows = refundMapper.selectList(new QueryWrapper<CardRefund>()
                .eq("status", "PENDING").orderByAsc("id"));
        List<Map<String, Object>> list = new java.util.ArrayList<>();
        for (CardRefund row : rows) {
            MemberCard card = cardMapper.selectById(row.getMemberCardId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("refund", row);
            item.put("cardNo", card == null ? "-" : card.getCardNo());
            item.put("category", card == null ? "-" : card.getCategory());
            list.add(item);
        }
        return list;
    }

    public List<CardRefund> byMember(Long memberId) {
        return refundMapper.selectList(new QueryWrapper<CardRefund>()
                .eq("member_id", memberId).orderByDesc("id"));
    }

    public List<CardRefund> listAll() {
        return refundMapper.selectList(new QueryWrapper<CardRefund>().orderByDesc("id").last("limit 200"));
    }

    @Transactional
    public Map<String, Object> approve(Long refundId, Long operatorId) {
        CardRefund refund = require(refundId);
        if (!"PENDING".equals(refund.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批（" + refund.getStatus() + "）");
        }
        MemberCard card = cardMapper.selectById(refund.getMemberCardId());
        if (card == null) {
            throw new BizException(40400, "会员卡不存在");
        }
        if (!"ACTIVE".equals(card.getStatus())) {
            throw new BizException(40900, "卡状态已不是 ACTIVE，不能退费");
        }

        refundMapper.update(null, new UpdateWrapper<CardRefund>()
                .eq("id", refundId).set("status", "APPROVED")
                .set("approved_by", operatorId).set("approved_at", timeService.now()));

        BigDecimal before = card.getBalance() == null ? BigDecimal.ZERO : card.getBalance();
        int rows = cardMapper.update(null, new UpdateWrapper<MemberCard>()
                .eq("id", card.getId())
                .eq("version", card.getVersion())
                .set("status", "REFUNDED")
                .set("balance", BigDecimal.ZERO)
                .set("remain_times", 0)
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BizException(40900, "该卡刚被其他操作修改，请重试");
        }

        if ("BALANCE".equals(refund.getType()) && before.signum() > 0) {
            BalanceLedger ledger = new BalanceLedger();
            ledger.setMemberCardId(card.getId());
            ledger.setMemberId(card.getMemberId());
            ledger.setChangeAmount(refund.getRefundAmount().negate());
            ledger.setBalanceBefore(before);
            ledger.setBalanceAfter(BigDecimal.ZERO);
            ledger.setType("REFUND");
            ledger.setOperatorId(operatorId);
            ledger.setRemark("退卡退费，原因：" + (refund.getReason() == null ? "-" : refund.getReason()));
            ledgerMapper.insert(ledger);
        }

        auditService.record(operatorId, "CARD_REFUND_APPROVE", "card_refund", refundId,
                "cardNo=" + card.getCardNo() + ",type=" + refund.getType()
                        + ",amount=" + refund.getRefundAmount().toPlainString());

        // 退卡后该会员名下「未开课」的预约一并取消并退课时，避免出现"卡已作废但课还挂着"。
        // 但如果该会员还有其它 ACTIVE 卡，说明只是退了其中一张，不能连带取消课程。
        int cancelledBookings = 0;
        int keptBookings = 0;
        Long otherActive = cardMapper.selectCount(new QueryWrapper<MemberCard>()
                .eq("member_id", card.getMemberId())
                .eq("status", "ACTIVE"));
        LocalDateTime now = timeService.now();
        List<com.gym.entity.Booking> bookings = bookingMapper.selectList(
                new QueryWrapper<com.gym.entity.Booking>()
                        .eq("member_id", card.getMemberId())
                        .eq("status", "BOOKED")
                        .ge("class_start_at", now));
        if (otherActive != null && otherActive > 0) {
            keptBookings = bookings.size();
            for (com.gym.entity.Booking booking : bookings) {
                memberNoticeMapper.insert(noticeFor(booking, "会员卡变更提醒",
                        "你已办理退卡，但名下仍有其它有效会员卡，原定 " + booking.getClassStartAt()
                                + " 的课程未取消，如需取消请手动操作。"));
            }
        } else {
            for (com.gym.entity.Booking booking : bookings) {
                int rows2 = bookingMapper.update(null, new UpdateWrapper<com.gym.entity.Booking>()
                        .eq("id", booking.getId())
                        .eq("status", "BOOKED")
                        .set("status", "CANCELLED")
                        .set("cancelled_at", now)
                        .set("cancel_note", "会员退卡，系统自动取消"));
                if (rows2 == 0) {
                    continue;
                }
                creditService.change(booking.getMemberId(), booking.getId(), 1,
                        "CANCEL_REFUND", "退卡自动退还");
                memberNoticeMapper.insert(noticeFor(booking, "会员卡已退，课程取消",
                        "你已办理退卡，原定 " + booking.getClassStartAt() + " 的课程已取消，1 课时已退回。"));
                cancelledBookings++;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("refundId", refundId);
        result.put("cardNo", card.getCardNo());
        result.put("type", refund.getType());
        result.put("refundAmount", refund.getRefundAmount());
        result.put("refundedAt", timeService.now());
        result.put("cancelledBookings", cancelledBookings);
        result.put("keptBookings", keptBookings);
        result.put("hasOtherActiveCard", otherActive != null && otherActive > 0);
        log.info("退卡批准 cardNo={} 类型={} 金额={} 取消预约 {} 笔", card.getCardNo(), refund.getType(),
                refund.getRefundAmount().toPlainString(), cancelledBookings);
        return result;
    }

    /** 退卡取消课程时给会员发通知。 */
    private com.gym.entity.MemberNotice noticeFor(com.gym.entity.Booking booking, String title, String content) {
        com.gym.entity.MemberNotice notice = new com.gym.entity.MemberNotice();
        notice.setMemberId(booking.getMemberId());
        notice.setType("CARD_REFUND");
        notice.setTitle(title);
        notice.setContent(content);
        notice.setRelatedId(booking.getId());
        notice.setIsRead(0);
        return notice;
    }

    public CardRefund reject(Long refundId, String reason, Long operatorId) {
        CardRefund refund = require(refundId);
        if (!"PENDING".equals(refund.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批（" + refund.getStatus() + "）");
        }
        refundMapper.update(null, new UpdateWrapper<CardRefund>()
                .eq("id", refundId).set("status", "REJECTED")
                .set("approved_by", operatorId).set("approved_at", timeService.now())
                .set("reject_reason", reason == null || reason.isBlank() ? "店长驳回" : reason));
        auditService.record(operatorId, "CARD_REFUND_REJECT", "card_refund", refundId, "reason=" + reason);
        return refundMapper.selectById(refundId);
    }

    private CardRefund require(Long id) {
        CardRefund refund = refundMapper.selectById(id);
        if (refund == null) {
            throw new BizException(40400, "退卡申请不存在");
        }
        return refund;
    }
}
