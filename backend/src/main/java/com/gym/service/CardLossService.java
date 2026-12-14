package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.CardReplacement;
import com.gym.entity.MemberCard;
import com.gym.mapper.CardReplacementMapper;
import com.gym.mapper.MemberCardMapper;
import java.math.BigDecimal;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会员卡挂失与补卡（新增功能）。
 *
 * 挂失：卡置 LOST，停止可用但保留数据；
 * 补卡：按原卡类型签发新卡号，继承余额/次数/折扣/到期日与卡种快照，
 *       原卡置 REPLACED，并写一条补卡记录。
 */
@Service
public class CardLossService {

    private static final Logger log = LoggerFactory.getLogger(CardLossService.class);

    private final MemberCardMapper cardMapper;
    private final CardReplacementMapper replacementMapper;
    private final com.gym.mapper.FreezeRequestMapper freezeMapper;
    private final com.gym.mapper.CardRefundMapper refundMapper;
    private final AuditService auditService;
    private final TimeService timeService;
    private final FreezeGuardService freezeGuard;

    public CardLossService(MemberCardMapper cardMapper, CardReplacementMapper replacementMapper,
                           com.gym.mapper.FreezeRequestMapper freezeMapper,
                           com.gym.mapper.CardRefundMapper refundMapper,
                           AuditService auditService, TimeService timeService,
                           FreezeGuardService freezeGuard) {
        this.cardMapper = cardMapper;
        this.replacementMapper = replacementMapper;
        this.freezeMapper = freezeMapper;
        this.refundMapper = refundMapper;
        this.auditService = auditService;
        this.timeService = timeService;
        this.freezeGuard = freezeGuard;
    }

    public MemberCard reportLoss(String cardNo, String reason, Long operatorId) {
        MemberCard card = require(cardNo);
        if (!"ACTIVE".equals(card.getStatus())) {
            throw new BizException(40900, "该卡当前状态不能挂失");
        }
        freezeGuard.ensureNotFrozen(card.getMemberId(), "挂失");
        cardMapper.update(null, new UpdateWrapper<MemberCard>()
                .eq("id", card.getId()).eq("status", "ACTIVE")
                .set("status", "LOST").setSql("version = version + 1"));
        auditService.record(operatorId, "CARD_REPORT_LOSS", "member_card", card.getId(),
                "cardNo=" + cardNo + ",reason=" + reason);
        return cardMapper.selectById(card.getId());
    }

    @Transactional
    public MemberCard replace(String oldCardNo, String reason, Long operatorId) {
        MemberCard old = require(oldCardNo);
        if (!"LOST".equals(old.getStatus())) {
            throw new BizException(40900, "只有已挂失的卡才能补卡");
        }
        freezeGuard.ensureNotFrozen(old.getMemberId(), "补卡");

        MemberCard fresh = new MemberCard();
        fresh.setCardNo(nextCardNo());
        fresh.setMemberId(old.getMemberId());
        fresh.setCardTypeId(old.getCardTypeId());
        fresh.setCategory(old.getCategory());
        fresh.setStatus("ACTIVE");
        fresh.setStartDate(old.getStartDate());
        fresh.setExpireDate(old.getExpireDate());
        fresh.setOriginalExpireDate(old.getOriginalExpireDate());
        fresh.setRemainTimes(old.getRemainTimes());
        fresh.setBalance(old.getBalance() == null ? BigDecimal.ZERO : old.getBalance());
        fresh.setDiscountRate(old.getDiscountRate());
        fresh.setSinglePrice(old.getSinglePrice());
        // 补卡不是一次新的售卡：sale_amount 留空，营业记录/看板不会重复计营业额
        fresh.setSaleAmount(null);
        fresh.setCreatedAt(timeService.now());
        fresh.setVersion(0);
        fresh.setDeleted(0);
        cardMapper.insert(fresh);

        cardMapper.update(null, new UpdateWrapper<MemberCard>()
                .eq("id", old.getId()).set("status", "REPLACED")
                .set("balance", BigDecimal.ZERO).set("remain_times", 0)
                .setSql("version = version + 1"));

        CardReplacement record = new CardReplacement();
        record.setOldCardId(old.getId());
        record.setNewCardId(fresh.getId());
        record.setMemberId(old.getMemberId());
        record.setReason(reason);
        record.setOperatorId(operatorId);
        replacementMapper.insert(record);

        // 未完成的冻结迁移到新卡，否则冻结顺延会作用在已作废的旧卡上
        int migrated = freezeMapper.update(null, new UpdateWrapper<com.gym.entity.FreezeRequest>()
                .eq("member_card_id", old.getId())
                .in("status", "PENDING", "APPROVED")
                .set("member_card_id", fresh.getId()));

        // 旧卡上待审批的退卡申请自动驳回，否则会卡在 PENDING 无法处理
        int rejectedRefunds = refundMapper.update(null, new UpdateWrapper<com.gym.entity.CardRefund>()
                .eq("member_card_id", old.getId())
                .eq("status", "PENDING")
                .set("status", "REJECTED")
                .set("reject_reason", "卡片已挂失补办，退卡申请自动驳回"));

        auditService.record(operatorId, "CARD_REPLACE", "member_card", fresh.getId(),
                "old=" + oldCardNo + ",new=" + fresh.getCardNo());
        log.info("补卡完成 old={} new={}", oldCardNo, fresh.getCardNo());
        return fresh;
    }

    public List<CardReplacement> list() {
        return replacementMapper.selectList(new QueryWrapper<CardReplacement>()
                .orderByDesc("id").last("limit 200"));
    }

    private MemberCard require(String cardNo) {
        MemberCard card = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                .eq("card_no", cardNo).last("limit 1"));
        if (card == null) {
            throw new BizException(40400, "卡号不存在");
        }
        return card;
    }

    /** 生成下一个卡号：MK + 4 位序号（按现有最大序号 +1）。 */
    private String nextCardNo() {
        List<MemberCard> all = cardMapper.selectList(new QueryWrapper<MemberCard>()
                .select("card_no").orderByDesc("id").last("limit 500"));
        int max = 0;
        for (MemberCard item : all) {
            String no = item.getCardNo();
            if (no != null && no.length() > 2) {
                try {
                    max = Math.max(max, Integer.parseInt(no.substring(2)));
                } catch (NumberFormatException ignored) {
                    // 非标准卡号忽略
                }
            }
        }
        return String.format("MK%04d", max + 1);
    }
}
