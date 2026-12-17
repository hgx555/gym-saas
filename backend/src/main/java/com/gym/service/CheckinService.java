package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.domain.CardPolicy;
import com.gym.dto.CheckinResult;
import com.gym.entity.CheckinRecord;
import com.gym.entity.FreezeRequest;
import com.gym.entity.Member;
import com.gym.entity.MemberCard;
import com.gym.mapper.CheckinRecordMapper;
import com.gym.mapper.FreezeRequestMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 入场核销（UNIT-07，REQ-F-002～006、REQ-QA-002/004）。
 *
 * 原子性：扣减与流水在同一事务；任一步失败全部回滚。
 * 幂等：先按 Idempotency-Key 查流水，命中直接返回首次结果；并发靠 uk_checkin_idem 兜底。
 * 并发：member_card.version 乐观锁条件更新。
 */
@Service
public class CheckinService {

    private final MemberCardMapper cardMapper;
    private final CheckinRecordMapper recordMapper;
    private final MemberMapper memberMapper;
    private final FreezeRequestMapper freezeMapper;
    private final TimeService timeService;
    private final AuditService auditService;
    private final CardStatusService cardStatusService;
    private final com.gym.mapper.StoreClosureMapper storeClosureMapper;
    private final com.gym.mapper.BalanceLedgerMapper balanceLedgerMapper;
    private final com.gym.mapper.BizReminderMapper reminderMapper;

    public CheckinService(MemberCardMapper cardMapper, CheckinRecordMapper recordMapper,
                          MemberMapper memberMapper, FreezeRequestMapper freezeMapper,
                          TimeService timeService, AuditService auditService,
                          CardStatusService cardStatusService,
                          com.gym.mapper.StoreClosureMapper storeClosureMapper,
                          com.gym.mapper.BalanceLedgerMapper balanceLedgerMapper,
                          com.gym.mapper.BizReminderMapper reminderMapper) {
        this.cardMapper = cardMapper;
        this.recordMapper = recordMapper;
        this.memberMapper = memberMapper;
        this.freezeMapper = freezeMapper;
        this.timeService = timeService;
        this.auditService = auditService;
        this.cardStatusService = cardStatusService;
        this.storeClosureMapper = storeClosureMapper;
        this.balanceLedgerMapper = balanceLedgerMapper;
        this.reminderMapper = reminderMapper;
    }

    @Transactional
    public CheckinResult checkIn(String cardNo, String idempotencyKey, Long operatorId) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BizException(40000, "缺少幂等键（请求头 Idempotency-Key）");
        }

        CheckinRecord exist = recordMapper.selectOne(new QueryWrapper<CheckinRecord>()
                .eq("idempotency_key", idempotencyKey).last("limit 1"));
        if (exist != null) {
            return toResult(exist, true);
        }

        MemberCard card = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                .eq("card_no", cardNo.trim()).last("limit 1"));
        if (card == null) {
            throw new BizException(40400, "卡号不存在");
        }

        LocalDate today = timeService.today();
        LocalDateTime now = timeService.now();

        // 门店停业期间暂停核销
        Long closed = storeClosureMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.gym.entity.StoreClosure>()
                        .eq("status", "ACTIVE").le("start_date", today).ge("end_date", today));
        if (closed != null && closed > 0) {
            throw new BizException(40900, "门店停业中，暂停入场");
        }

        if (!"ACTIVE".equals(card.getStatus())) {
            throw new BizException(40900,
                    "FROZEN".equals(card.getStatus()) ? "会籍冻结中，暂不能入场" : "卡状态异常，不能入场");
        }
        if (CardPolicy.isExpired(card, today)) {
            // REQ-F-005：过期同时置 EXPIRED（独立事务，避免随本次核销回滚）
            cardStatusService.mark(card.getId(), "EXPIRED");
            throw new BizException(40900, "会籍已于 " + card.getExpireDate() + " 到期");
        }
        // 冻结区间内不得入场（REQ-F-020）：冻结只顺延到期日，不改 status，
        // 所以这里必须按 freeze_request 的有效区间判断，否则"冻结中"形同虚设。
        // 会籍冻结是会员级：只要该会员有生效中的冻结，任何一张卡都不能入场
        Long inFrozenWindow = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", card.getMemberId())
                .eq("status", "APPROVED")
                .le("start_date", today)
                .ge("end_date", today));
        if (inFrozenWindow != null && inFrozenWindow > 0) {
            throw new BizException(40900, "会籍冻结中（" + today + "），暂不能入场");
        }

        String consumeType;
        BigDecimal amount = BigDecimal.ZERO.setScale(2);
        Integer timesBefore = null;
        Integer timesAfter = null;
        BigDecimal balanceBefore = null;
        BigDecimal balanceAfter = null;

        switch (card.getCategory()) {
            case CardPolicy.CATEGORY_COUNT -> {
                if (!CardPolicy.hasTimes(card)) {
                    // REQ-F-003：次数用尽置 USED_UP
                    cardStatusService.mark(card.getId(), "USED_UP");
                    throw new BizException(40900, "次数已用尽，请联系前台续卡");
                }
                consumeType = "TIMES";
                timesBefore = card.getRemainTimes();
                timesAfter = timesBefore - 1;
            }
            case CardPolicy.CATEGORY_VALUE -> {
                BigDecimal cost = CardPolicy.valueCost(card);
                BigDecimal balance = card.getBalance() == null ? BigDecimal.ZERO.setScale(2) : card.getBalance();
                if (balance.compareTo(cost) < 0) {
                    throw new BizException(40900, "余额不足（本次需 " + cost.toPlainString()
                            + "，当前余额 " + balance.toPlainString() + "）");
                }
                consumeType = "BALANCE";
                amount = cost;
                balanceBefore = balance;
                balanceAfter = balance.subtract(cost);
            }
            default -> consumeType = "UNLIMITED";
        }

        // 乐观锁：只有 version 未变才更新成功
        UpdateWrapper<MemberCard> update = new UpdateWrapper<MemberCard>()
                .eq("id", card.getId())
                .eq("version", card.getVersion())
                .setSql("version = version + 1");
        if (timesAfter != null) {
            update.set("remain_times", timesAfter);
            // REQ-F-003：这一次扣完即置 USED_UP，不要等下次来才标记
            if (timesAfter <= 0) {
                update.set("status", "USED_UP");
            }
        }
        if (balanceAfter != null) {
            update.set("balance", balanceAfter);
        }
        int rows = cardMapper.update(null, update);
        if (rows == 0) {
            throw new BizException(40900, "该卡正在被其他操作修改，请重试");
        }

        // 储值卡消费写余额流水（与充值共用同一张表）
        if (balanceBefore != null && balanceAfter != null) {
            com.gym.entity.BalanceLedger ledger = new com.gym.entity.BalanceLedger();
            ledger.setMemberCardId(card.getId());
            ledger.setMemberId(card.getMemberId());
            ledger.setChangeAmount(balanceAfter.subtract(balanceBefore));
            ledger.setBalanceBefore(balanceBefore);
            ledger.setBalanceAfter(balanceAfter);
            ledger.setType("CONSUME");
            ledger.setOperatorId(operatorId);
            ledger.setRemark("入场核销");
            balanceLedgerMapper.insert(ledger);
        }

        CheckinRecord record = new CheckinRecord();
        record.setMemberId(card.getMemberId());
        record.setMemberCardId(card.getId());
        record.setCheckinAt(now);
        record.setConsumeType(consumeType);
        record.setConsumeAmount(amount);
        record.setTimesBefore(timesBefore);
        record.setTimesAfter(timesAfter);
        record.setBalanceBefore(balanceBefore);
        record.setBalanceAfter(balanceAfter);
        record.setOperatorId(operatorId);
        record.setIdempotencyKey(idempotencyKey);

        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // 并发下同一幂等键被另一请求先写入：返回那一条，不再扣减
            CheckinRecord first = recordMapper.selectOne(new QueryWrapper<CheckinRecord>()
                    .eq("idempotency_key", idempotencyKey).last("limit 1"));
            if (first != null) {
                return toResult(first, true);
            }
            throw new BizException(40900, "重复提交，请重试");
        }
        // 会员重新入场后，旧的“连续 30 日未入场”提醒自动标记为已处理（同一 idle 期结束）
        reminderMapper.update(null, new UpdateWrapper<com.gym.entity.BizReminder>()
                .eq("member_id", card.getMemberId())
                .eq("biz_type", "INACTIVE_30")
                .eq("handled", 0)
                .set("handled", 1)
                .set("handle_at", now));
        auditService.record(operatorId, "CHECKIN", "checkin_record", record.getId(),
                "cardNo=" + card.getCardNo() + ",type=" + consumeType + ",amount=" + amount.toPlainString());
        return toResult(record, false);
    }

    public List<CheckinRecord> records(Long memberId) {
        QueryWrapper<CheckinRecord> qw = new QueryWrapper<>();
        if (memberId != null) {
            qw.eq("member_id", memberId);
        }
        qw.orderByDesc("id").last("limit 50");
        List<CheckinRecord> list = recordMapper.selectList(qw);
        if (!list.isEmpty()) {
            java.util.Set<Long> cardIds = new java.util.HashSet<>();
            for (CheckinRecord r : list) {
                if (r.getMemberCardId() != null) cardIds.add(r.getMemberCardId());
            }
            java.util.Map<Long, String> cardNos = new java.util.HashMap<>();
            if (!cardIds.isEmpty()) {
                for (MemberCard c : cardMapper.selectBatchIds(cardIds)) {
                    cardNos.put(c.getId(), c.getCardNo());
                }
            }
            for (CheckinRecord r : list) {
                r.setCardNo(cardNos.getOrDefault(r.getMemberCardId(), "—"));
            }
        }
        return list;
    }

    private CheckinResult toResult(CheckinRecord record, boolean duplicated) {
        MemberCard card = cardMapper.selectById(record.getMemberCardId());
        Member member = memberMapper.selectById(record.getMemberId());

        CheckinResult result = new CheckinResult();
        result.setAllowed(true);
        result.setReasonCode(null);
        result.setConsumeAmount(record.getConsumeAmount());
        result.setConsumeType(record.getConsumeType());
        result.setCardNo(card == null ? null : card.getCardNo());
        result.setMemberName(member == null ? null : member.getName());
        result.setRemainTimes(record.getTimesAfter());
        result.setBalance(record.getBalanceAfter());
        result.setCheckinAt(record.getCheckinAt());
        result.setDuplicated(duplicated);
        return result;
    }
}
