package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.CourseCreditLedger;
import com.gym.mapper.CourseCreditLedgerMapper;
import java.util.List;
import org.springframework.stereotype.Service;

/** 课时台账（UNIT-09）：只追加，余额由流水汇总，不提供直接改余额的入口。 */
@Service
public class CreditService {

    private final CourseCreditLedgerMapper ledgerMapper;
    private final TimeService timeService;

    public CreditService(CourseCreditLedgerMapper ledgerMapper, TimeService timeService) {
        this.ledgerMapper = ledgerMapper;
        this.timeService = timeService;
    }

    public int balance(Long memberId) {
        List<CourseCreditLedger> list = ledgerMapper.selectList(
                new QueryWrapper<CourseCreditLedger>().eq("member_id", memberId));
        return list.stream().mapToInt(CourseCreditLedger::getChangeAmount).sum();
    }

    /** 写一条流水并返回变更后余额；余额不足直接拒绝。 */
    public int change(Long memberId, Long bookingId, int delta, String reason, String remark) {
        int after = balance(memberId) + delta;
        if (after < 0) {
            throw new BizException(40900, "课时不足，无法预约");
        }
        CourseCreditLedger ledger = new CourseCreditLedger();
        ledger.setMemberId(memberId);
        ledger.setBookingId(bookingId);
        ledger.setChangeAmount(delta);
        ledger.setBalanceAfter(after);
        ledger.setReason(reason);
        ledger.setRemark(remark);
        // 业务时间统一走模拟时钟；否则按天统计课时消耗会落到真实日期
        ledger.setCreatedAt(timeService.now());
        ledgerMapper.insert(ledger);
        return after;
    }

    public List<CourseCreditLedger> history(Long memberId) {
        return ledgerMapper.selectList(new QueryWrapper<CourseCreditLedger>()
                .eq("member_id", memberId).orderByDesc("id").last("limit 50"));
    }
}
