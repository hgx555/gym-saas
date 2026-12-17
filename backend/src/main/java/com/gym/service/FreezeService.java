package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.dto.FreezeApplyRequest;
import com.gym.dto.FreezeResult;
import com.gym.entity.FreezeRequest;
import com.gym.entity.MemberCard;
import com.gym.mapper.FreezeRequestMapper;
import com.gym.mapper.MemberCardMapper;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 会籍冻结（UNIT-06，REQ-F-020～023）。
 *
 * 冻结的是「会员 / 会籍」，不是某一张卡：
 *   - 申请只需要开始/结束日期 + 原因，不再选卡；
 *   - 冻结期间该会员所有卡都不能核销、充值、退款、挂失补卡，也不能预约课时；
 *   - 批准时顺延该会员所有 ACTIVE 卡的到期日，提前解冻只保留实际冻结天数；
 *   - 卡页面显示的 FROZEN 由 CardService 按“会员当天是否有 APPROVED 冻结”计算。
 *
 * freeze_request.member_card_id 仍保留，作为申请记录的主卡/追溯用，不参与业务范围判断。
 */
@Service
public class FreezeService {

    private static final Logger log = LoggerFactory.getLogger(FreezeService.class);

    private final FreezeRequestMapper freezeMapper;
    private final MemberCardMapper cardMapper;
    private final SysConfigService configService;
    private final TransactionTemplate transactionTemplate;
    private final AuditService auditService;
    private final TimeService timeService;

    public FreezeService(FreezeRequestMapper freezeMapper,
                         MemberCardMapper cardMapper,
                         SysConfigService configService,
                         PlatformTransactionManager transactionManager,
                         AuditService auditService,
                         TimeService timeService) {
        this.freezeMapper = freezeMapper;
        this.cardMapper = cardMapper;
        this.configService = configService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.auditService = auditService;
        this.timeService = timeService;
    }

    /** 提交会籍冻结申请：只落 PENDING，到期日保持不变，等店长审批。 */
    public FreezeResult apply(FreezeApplyRequest req, Long operatorId, Long memberId) {
        if (memberId == null) {
            throw new BizException(40000, "请指定会员");
        }
        List<MemberCard> activeCards = activeCards(memberId);
        if (activeCards.isEmpty()) {
            throw new BizException(40900, "当前会员没有有效会员卡，无法申请冻结");
        }
        LocalDate currentDate = timeService.today();
        Long currentFrozen = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", memberId)
                .eq("status", "APPROVED")
                .le("start_date", currentDate)
                .ge("end_date", currentDate));
        if (currentFrozen != null && currentFrozen > 0) {
            throw new BizException(40900, "该会员会籍正在冻结中，不能重复申请");
        }
        MemberCard primary = activeCards.get(0);

        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(req.getStartDate());
            end = LocalDate.parse(req.getEndDate());
        } catch (Exception e) {
            throw new BizException(40000, "日期格式应为 yyyy-MM-dd");
        }
        if (end.isBefore(start)) {
            throw new BizException(40000, "结束日期不能早于开始日期");
        }
        LocalDate today = timeService.today();
        if (start.isBefore(today)) {
            throw new BizException(40000, "冻结开始日期不能早于今天");
        }

        int days = (int) (ChronoUnit.DAYS.between(start, end) + 1);
        int minDays = configService.getInt("FREEZE.MIN_DAYS", 1);
        int maxDays = configService.getInt("FREEZE.MAX_DAYS", 30);
        if (days < minDays || days > maxDays) {
            throw reject(primary, memberId, start, end, days, operatorId, req.getReason(),
                    "冻结天数必须在 " + minDays + "~" + maxDays + " 天之间");
        }

        int maxTimes = configService.getInt("FREEZE.MAX_TIMES_PER_YEAR", 3);
        long used = countUsed(memberId, start.getYear());
        // 待审批的申请也要占名额：否则可先连提 4 笔不重叠的 PENDING，再全部批准，突破每年 3 次
        long pending = countPending(memberId, start.getYear());
        if (used + pending >= maxTimes) {
            // 没有待审批时沿用原有文案（验收清单里有逐字断言）
            String countText = pending == 0
                    ? "今年已冻结 " + used + " 次"
                    : "今年已申请或冻结 " + (used + pending) + " 次";
            throw reject(primary, memberId, start, end, days, operatorId, req.getReason(),
                    countText + "（每年最多 " + maxTimes + " 次），本次申请被拒绝");
        }

        long overlap = countOverlap(memberId, start, end);
        if (overlap > 0) {
            throw reject(primary, memberId, start, end, days, operatorId, req.getReason(),
                    "与已有冻结区间重叠，请调整日期");
        }

        FreezeRequest record = newRequest(primary, memberId, start, end, days, req.getReason());
        record.setStatus("PENDING");
        freezeMapper.insert(record);
        auditService.record(operatorId, "FREEZE_APPLY", "freeze_request", record.getId(),
                "memberId=" + memberId + ",days=" + days + ",range=" + start + "~" + end
                        + ",reason=" + safe(req.getReason()));

        FreezeResult result = new FreezeResult();
        result.setFreezeId(record.getId());
        result.setDays(days);
        result.setOldExpireDate(primary.getExpireDate());
        result.setNewExpireDate(primary.getExpireDate() == null
                ? null : primary.getExpireDate().plusDays(days));
        result.setAffectedCards(activeCards.size());
        // 本次申请也占名额：pending 按"未到期且待审批"统计，提交后本年度已占用的次数要含本次
        result.setUsedThisYear((int) (used + pending + 1));
        result.setMaxTimesPerYear(maxTimes);
        return result;
    }

    /** 店长批准：顺延该会员所有 ACTIVE 卡的到期日。 */
    public FreezeResult approve(Long freezeId, Long operatorId) {
        FreezeRequest record = require(freezeId);
        if (!"PENDING".equals(record.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批");
        }
        if (record.getEndDate() != null && record.getEndDate().isBefore(timeService.today())) {
            throw new BizException(40900, "该申请已过期（截止日期 " + record.getEndDate() + "），不能再批准");
        }
        List<MemberCard> cards = activeCards(record.getMemberId());
        if (cards.isEmpty()) {
            throw new BizException(40900, "当前会员没有有效会员卡，不能批准冻结");
        }
        // 审批时再校验一次年度次数：兼容修复前遗留的多笔 PENDING 申请（并发/旧数据）
        int maxTimesAtApprove = configService.getInt("FREEZE.MAX_TIMES_PER_YEAR", 3);
        long usedAtApprove = countUsed(record.getMemberId(), record.getStartDate().getYear());
        if (usedAtApprove >= maxTimesAtApprove) {
            String reason = "今年已冻结 " + usedAtApprove + " 次（每年最多 " + maxTimesAtApprove + " 次），审批时校验未通过";
            freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                    .eq("id", record.getId())
                    .eq("status", "PENDING")
                    .set("status", "REJECTED")
                    .set("reject_reason", reason)
                    .set("approved_by", operatorId)
                    .set("approved_at", timeService.now()));
            auditService.record(operatorId, "FREEZE_REJECT", "freeze_request", record.getId(),
                    "reason=" + reason);
            throw new BizException(40900, reason);
        }

        return transactionTemplate.execute(status -> {
            freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                    .eq("id", record.getId())
                    .set("status", "APPROVED")
                    .set("approved_by", operatorId)
                    .set("approved_at", timeService.now()));

            MemberCard primary = cards.get(0);
            LocalDate primaryOld = primary.getExpireDate();
            LocalDate primaryNew = primaryOld.plusDays(record.getDays());
            for (MemberCard card : cards) {
                LocalDate oldExpire = card.getExpireDate();
                LocalDate newExpire = oldExpire.plusDays(record.getDays());
                cardMapper.update(null, new UpdateWrapper<MemberCard>()
                        .eq("id", card.getId())
                        .set("expire_date", newExpire)
                        .set("original_expire_date",
                                card.getOriginalExpireDate() == null ? oldExpire : card.getOriginalExpireDate()));
            }

            auditService.record(operatorId, "FREEZE_APPROVE", "freeze_request", record.getId(),
                    "memberId=" + record.getMemberId() + ",cards=" + cards.size()
                            + ",days=" + record.getDays() + ",old=" + primaryOld + ",new=" + primaryNew);

            FreezeResult result = new FreezeResult();
            result.setFreezeId(record.getId());
            result.setDays(record.getDays());
            result.setOldExpireDate(primaryOld);
            result.setNewExpireDate(primaryNew);
            result.setAffectedCards(cards.size());
            result.setUsedThisYear((int) countUsed(record.getMemberId(), record.getStartDate().getYear()));
            result.setMaxTimesPerYear(configService.getInt("FREEZE.MAX_TIMES_PER_YEAR", 3));
            return result;
        });
    }

    /** 店长驳回。 */
    public FreezeRequest reject(Long freezeId, String reason, Long operatorId) {
        FreezeRequest record = require(freezeId);
        if (!"PENDING".equals(record.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批");
        }
        freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                .eq("id", freezeId)
                .set("status", "REJECTED")
                .set("reject_reason", reason == null || reason.isBlank() ? "店长驳回" : reason)
                .set("approved_by", operatorId)
                .set("approved_at", timeService.now()));
        auditService.record(operatorId, "FREEZE_REJECT", "freeze_request", freezeId,
                "reason=" + reason);
        return freezeMapper.selectById(freezeId);
    }

    /**
     * 提前解冻：按实际冻结天数保留顺延，剩余天数退回到所有 ACTIVE 卡。
     * 例：申请 12-01~12-10（10 天），12-05 解冻 → 实际 5 天（含当天），只顺延 5 天。
     * 未来生效的冻结提前解冻：实际 0 天，全退。
     */
    public FreezeResult unfreeze(Long freezeId, Long operatorId) {
        FreezeRequest record = require(freezeId);
        if (!"APPROVED".equals(record.getStatus())) {
            throw new BizException(40900, "只有已批准的冻结可以解冻");
        }
        LocalDate today = timeService.today();
        if (today.isAfter(record.getEndDate())) {
            throw new BizException(40900, "该冻结已于 " + record.getEndDate() + " 结束，无需解冻");
        }
        long usedDays = today.isBefore(record.getStartDate())
                ? 0
                : ChronoUnit.DAYS.between(record.getStartDate(), today) + 1;
        int remainDays = (int) (record.getDays() - usedDays);
        if (remainDays <= 0) {
            throw new BizException(40900, "已无剩余冻结天数，无需解冻");
        }

        List<MemberCard> cards = activeCards(record.getMemberId());
        if (cards.isEmpty()) {
            throw new BizException(40900, "当前会员没有有效会员卡，无法解冻");
        }

        return transactionTemplate.execute(status -> {
            freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                    .eq("id", freezeId)
                    .set("status", "UNFROZEN")
                    .set("end_date", today.isBefore(record.getStartDate())
                            ? record.getStartDate().minusDays(1)
                            : today.minusDays(1))
                    .set("days", usedDays));

            MemberCard primary = cards.get(0);
            LocalDate primaryOld = primary.getExpireDate();
            LocalDate primaryNew = primaryOld.minusDays(remainDays);
            for (MemberCard card : cards) {
                LocalDate oldExpire = card.getExpireDate();
                LocalDate newExpire = oldExpire.minusDays(remainDays);
                cardMapper.update(null, new UpdateWrapper<MemberCard>()
                        .eq("id", card.getId())
                        .set("expire_date", newExpire));
            }

            auditService.record(operatorId, "FREEZE_UNFREEZE", "freeze_request", freezeId,
                    "memberId=" + record.getMemberId() + ",cards=" + cards.size()
                            + ",usedDays=" + usedDays + ",refundDays=" + remainDays
                            + ",old=" + primaryOld + ",new=" + primaryNew);

            FreezeResult result = new FreezeResult();
            result.setFreezeId(freezeId);
            result.setDays((int) usedDays);
            result.setOldExpireDate(primaryOld);
            result.setNewExpireDate(primaryNew);
            result.setAffectedCards(cards.size());
            result.setUsedThisYear((int) countUsed(record.getMemberId(), record.getStartDate().getYear()));
            result.setMaxTimesPerYear(configService.getInt("FREEZE.MAX_TIMES_PER_YEAR", 3));
            return result;
        });
    }

    public List<FreezeRequest> pending() {
        expireOverduePending();
        return freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("status", "PENDING").orderByAsc("id"));
    }

    /** 申请截止日期已过还没审批：自动置为 REJECTED，避免过期申请继续待审/审批成“未来冻结”。 */
    private void expireOverduePending() {
        LocalDate today = timeService.today();
        List<FreezeRequest> list = freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("status", "PENDING").orderByAsc("id"));
        for (FreezeRequest record : list) {
            if (record.getEndDate() != null && record.getEndDate().isBefore(today)) {
                String reason = "申请已过期（截止日期 " + record.getEndDate() + "）";
                int rows = freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                        .eq("id", record.getId())
                        .eq("status", "PENDING")
                        .set("status", "REJECTED")
                        .set("reject_reason", reason)
                        .set("approved_at", timeService.now()));
                if (rows > 0) {
                    auditService.record(null, "FREEZE_EXPIRE", "freeze_request", record.getId(),
                            "endDate=" + record.getEndDate());
                }
            }
        }
    }

    /** 已批准且尚未结束的冻结，供店长选择提前解冻。 */
    public List<FreezeRequest> active() {
        return freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("status", "APPROVED")
                .ge("end_date", timeService.today())
                .orderByAsc("start_date"));
    }

    public List<FreezeRequest> historyByMember(Long memberId) {
        expireOverduePending();
        return freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("member_id", memberId).orderByDesc("id"));
    }

    public List<FreezeRequest> history(Long memberCardId, Long actorMemberId) {
        expireOverduePending();
        if (actorMemberId != null) {
            MemberCard card = cardMapper.selectById(memberCardId);
            if (card != null && !actorMemberId.equals(card.getMemberId())) {
                throw new BizException(40300, "无权查看他人的冻结记录");
            }
        }
        return freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("member_card_id", memberCardId).orderByDesc("id"));
    }

    private List<MemberCard> activeCards(Long memberId) {
        return cardMapper.selectList(new QueryWrapper<MemberCard>()
                .eq("member_id", memberId)
                .eq("status", "ACTIVE")
                .orderByAsc("id"));
    }

    private FreezeRequest require(Long freezeId) {
        FreezeRequest record = freezeMapper.selectById(freezeId);
        if (record == null) {
            throw new BizException(40400, "冻结申请不存在");
        }
        return record;
    }

    /** 冻结次数按会员统计；提前解冻过的记录仍然占用当年的次数。 */
    private long countUsed(Long memberId, int year) {
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", memberId)
                .in("status", "APPROVED", "UNFROZEN")
                .apply("YEAR(start_date) = {0}", year));
        return count == null ? 0 : count;
    }

    /** 未过期的待审批申请按 start_date 所属年份计数，用于年度次数上限校验。 */
    private long countPending(Long memberId, int year) {
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", memberId)
                .eq("status", "PENDING")
                .ge("end_date", timeService.today())
                .apply("YEAR(start_date) = {0}", year));
        return count == null ? 0 : count;
    }

    /** 区间交集按会员判断：已有.start <= 新.end 且 已有.end >= 新.start。 */
    private long countOverlap(Long memberId, LocalDate start, LocalDate end) {
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", memberId)
                .in("status", "PENDING", "APPROVED")
                .le("start_date", end)
                .ge("end_date", start));
        return count == null ? 0 : count;
    }

    private FreezeRequest newRequest(MemberCard primary, Long memberId, LocalDate start,
                                     LocalDate end, int days, String reason) {
        FreezeRequest record = new FreezeRequest();
        record.setMemberCardId(primary.getId());
        record.setMemberId(memberId);
        record.setStartDate(start);
        record.setEndDate(end);
        record.setDays(days);
        record.setReason(reason);
        // 红线：所有"当前时间"必须走 TimeService，否则模拟时钟下留痕时间对不上
        record.setAppliedAt(timeService.now());
        return record;
    }

    /** 校验不通过时也写一条 REJECTED 留痕，便于演示 V4 的证据。 */
    private BizException reject(MemberCard primary, Long memberId, LocalDate start, LocalDate end,
                                int days, Long operatorId, String reason, String rejectReason) {
        FreezeRequest record = newRequest(primary, memberId, start, end, days, reason);
        record.setStatus("REJECTED");
        record.setRejectReason(rejectReason);
        freezeMapper.insert(record);
        auditService.record(operatorId, "FREEZE_REJECT", "freeze_request", record.getId(),
                "memberId=" + memberId + ",reason=" + rejectReason);
        return new BizException(40900, rejectReason);
    }

    private String safe(String text) {
        return text == null ? "" : text;
    }
}
