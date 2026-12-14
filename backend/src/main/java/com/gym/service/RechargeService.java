package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.BalanceLedger;
import com.gym.entity.MemberCard;
import com.gym.mapper.BalanceLedgerMapper;
import com.gym.mapper.MemberCardMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 储值卡充值（新增功能）。
 *
 * 只允许给「储值卡（VALUE）」充值；用 version 条件更新做乐观锁，
 * 与核销共用同一个版本号，避免"充值时核销"把余额算错。
 * 每笔充值都写 balance_ledger，消费流水由核销写入。
 */
@Service
public class RechargeService {

    private static final Logger log = LoggerFactory.getLogger(RechargeService.class);
    private static final BigDecimal MIN = new BigDecimal("0.01");
    private static final BigDecimal MAX = new BigDecimal("50000.00");

    private final MemberCardMapper cardMapper;
    private final BalanceLedgerMapper ledgerMapper;
    private final AuditService auditService;
    private final TimeService timeService;
    private final FreezeGuardService freezeGuard;

    public RechargeService(MemberCardMapper cardMapper, BalanceLedgerMapper ledgerMapper,
                           AuditService auditService, TimeService timeService,
                           FreezeGuardService freezeGuard) {
        this.cardMapper = cardMapper;
        this.ledgerMapper = ledgerMapper;
        this.auditService = auditService;
        this.timeService = timeService;
        this.freezeGuard = freezeGuard;
    }

    @Transactional
    public BalanceLedger recharge(String cardNo, BigDecimal amount, String remark, Long operatorId,
                                  String idempotencyKey) {
        // 幂等：同一 Idempotency-Key 只充一次（防前台双击重复充钱）
        if (idempotencyKey != null) {
            if (idempotencyKey.length() > 80) {
                throw new BizException(40000, "幂等键长度不能超过 80 个字符");
            }
            if (!idempotencyKey.isBlank()) {
                BalanceLedger exists = ledgerMapper.selectOne(new QueryWrapper<BalanceLedger>()
                        .eq("idempotency_key", idempotencyKey).last("limit 1"));
                if (exists != null) {
                    // 键被别的卡复用：返回别人的流水会误导，直接拒绝
                    MemberCard current = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                            .eq("card_no", cardNo).last("limit 1"));
                    if (current == null || !exists.getMemberCardId().equals(current.getId())) {
                        throw new BizException(40900, "幂等键已被其它请求使用，请刷新后重试");
                    }
                    return exists;
                }
            }
        }
        if (amount == null) {
            throw new BizException(40000, "请填写充值金额");
        }
        amount = amount.setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(MIN) < 0) {
            throw new BizException(40000, "单次充值金额不能小于 " + MIN.toPlainString());
        }
        if (amount.compareTo(MAX) > 0) {
            throw new BizException(40000, "单次充值金额不能超过 " + MAX.toPlainString());
        }

        MemberCard card = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                .eq("card_no", cardNo).last("limit 1"));
        if (card == null) {
            throw new BizException(40400, "卡号不存在");
        }
        if (!"VALUE".equals(card.getCategory())) {
            throw new BizException(40900, "只有储值卡可以充值，当前卡类型：" + card.getCategory());
        }
        if (!"ACTIVE".equals(card.getStatus())) {
            throw new BizException(40900, "该卡当前状态不能充值");
        }
        freezeGuard.ensureNotFrozen(card.getMemberId(), "充值");

        BigDecimal before = card.getBalance() == null ? BigDecimal.ZERO : card.getBalance();
        BigDecimal after = before.add(amount);

        int rows = cardMapper.update(null, new UpdateWrapper<MemberCard>()
                .eq("id", card.getId())
                .eq("version", card.getVersion())
                .set("balance", after)
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BizException(40900, "卡余额刚被其他操作修改，请重试");
        }

        BalanceLedger ledger = new BalanceLedger();
        ledger.setMemberCardId(card.getId());
        ledger.setMemberId(card.getMemberId());
        ledger.setChangeAmount(amount);
        ledger.setBalanceBefore(before);
        ledger.setBalanceAfter(after);
        ledger.setType("RECHARGE");
        ledger.setOperatorId(operatorId);
        ledger.setRemark(remark);
        ledger.setIdempotencyKey(idempotencyKey);
        // 业务时间：营业额按模拟日期统计时不能依赖数据库真实 CURRENT_TIMESTAMP
        ledger.setCreatedAt(timeService.now());
        try {
            ledgerMapper.insert(ledger);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            // 并发下同一幂等键已被另一请求写入：返回那一条
            BalanceLedger exists = ledgerMapper.selectOne(new QueryWrapper<BalanceLedger>()
                    .eq("idempotency_key", idempotencyKey).last("limit 1"));
            if (exists != null) {
                return exists;
            }
            throw new BizException(40900, "充值请求重复，请刷新后查看余额");
        }

        auditService.record(operatorId, "CARD_RECHARGE", "member_card", card.getId(),
                "cardNo=" + cardNo + ",amount=" + amount.toPlainString()
                        + ",before=" + before.toPlainString() + ",after=" + after.toPlainString());
        log.info("储值卡充值 cardNo={} amount={} {} → {}", cardNo, amount.toPlainString(),
                before.toPlainString(), after.toPlainString());
        return ledger;
    }

    /** 某张卡的余额流水（充值 + 消费）。 */
    public List<BalanceLedger> ledger(String cardNo) {
        MemberCard card = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                .eq("card_no", cardNo).last("limit 1"));
        if (card == null) {
            throw new BizException(40400, "卡号不存在");
        }
        return ledgerMapper.selectList(new QueryWrapper<BalanceLedger>()
                .eq("member_card_id", card.getId()).orderByDesc("id").last("limit 100"));
    }
}
