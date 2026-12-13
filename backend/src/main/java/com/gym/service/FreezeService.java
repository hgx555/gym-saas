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
 * 流程：会员提交申请 → status=PENDING（此时不动到期日）→ 店长批准（顺延到期日）/ 驳回；
 * 已批准的冻结支持“提前解冻”：只顺延实际冻结的天数，剩余天数退回。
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

    /** 提交申请：只落 PENDING，到期日保持不变，等店长审批。 */
    public FreezeResult apply(FreezeApplyRequest req, Long operatorId, Long actorMemberId) {
        MemberCard card = cardMapper.selectById(req.getMemberCardId());
        if (card == null) {
            throw new BizException(40400, "会员卡不存在");
        }
        if (actorMemberId != null && !actorMemberId.equals(card.getMemberId())) {
            throw new BizException(40300, "只能为本人会员卡申请冻结");
        }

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
        // 结束日期可以超过当前到期日（冻结会顺延到期日，V5 的 2026-12-31~2027-01-09 就是这种场景），
        // 但开始日期必须在卡的有效期内。
        if (card.getExpireDate() != null && start.isAfter(card.getExpireDate())) {
            throw new BizException(40000, "冻结开始日期不能晚于会员卡到期日 " + card.getExpireDate());
        }

        int days = (int) (ChronoUnit.DAYS.between(start, end) + 1);
        int minDays = configService.getInt("FREEZE.MIN_DAYS", 1);
        int maxDays = configService.getInt("FREEZE.MAX_DAYS", 30);
        if (days < minDays || days > maxDays) {
            throw reject(card, start, end, days, operatorId,
                    "冻结天数必须在 " + minDays + "~" + maxDays + " 天之间");
        }

        int maxTimes = configService.getInt("FREEZE.MAX_TIMES_PER_YEAR", 3);
        long used = countApproved(card.getId(), start.getYear());
        if (used >= maxTimes) {
            throw reject(card, start, end, days, operatorId,
                    "今年已冻结 " + used + " 次（每年最多 " + maxTimes + " 次），本次申请被拒绝");
        }

        long overlap = countOverlap(card.getId(), start, end);
        if (overlap > 0) {
            throw reject(card, start, end, days, operatorId, "与已有冻结区间重叠，请调整日期");
        }

        FreezeRequest record = newRequest(card, start, end, days, operatorId);
        record.setStatus("PENDING");
        freezeMapper.insert(record);
        auditService.record(operatorId, "FREEZE_APPLY", "freeze_request", record.getId(),
                "cardId=" + card.getId() + ",days=" + days + ",range=" + start + "~" + end);

        FreezeResult result = new FreezeResult();
        result.setFreezeId(record.getId());
        result.setDays(days);
        result.setOldExpireDate(card.getExpireDate());
        result.setNewExpireDate(card.getExpireDate() == null ? null : card.getExpireDate().plusDays(days));
        result.setUsedThisYear((int) used);
        result.setMaxTimesPerYear(maxTimes);
        return result;
    }

    /** 店长批准：把到期日顺延 days 天。 */
    public FreezeResult approve(Long freezeId, Long operatorId) {
        FreezeRequest record = require(freezeId);
        if (!"PENDING".equals(record.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批（" + record.getStatus() + "）");
        }
        if (record.getEndDate() != null && record.getEndDate().isBefore(timeService.today())) {
            throw new BizException(40900, "该申请已过期（截止日期 " + record.getEndDate() + "），不能再批准");
        }
        MemberCard card = cardMapper.selectById(record.getMemberCardId());
        if (card == null) {
            throw new BizException(40400, "会员卡不存在");
        }
        // 卡已挂失/退卡/作废时，顺延到期日没有意义
        if (!"ACTIVE".equals(card.getStatus())) {
            throw new BizException(40900, "卡状态为 " + card.getStatus() + "，不能批准冻结");
        }

        return transactionTemplate.execute(status -> {
            LocalDate oldExpire = card.getExpireDate();
            LocalDate newExpire = oldExpire.plusDays(record.getDays());

            freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                    .eq("id", record.getId())
                    .set("status", "APPROVED")
                    .set("approved_by", operatorId)
                    .set("approved_at", timeService.now()));

            cardMapper.update(null, new UpdateWrapper<MemberCard>()
                    .eq("id", card.getId())
                    .set("expire_date", newExpire)
                    .set("original_expire_date",
                            card.getOriginalExpireDate() == null ? oldExpire : card.getOriginalExpireDate()));

            auditService.record(operatorId, "FREEZE_APPROVE", "freeze_request", record.getId(),
                    "cardId=" + card.getId() + ",days=" + record.getDays()
                            + ",old=" + oldExpire + ",new=" + newExpire);

            FreezeResult result = new FreezeResult();
            result.setFreezeId(record.getId());
            result.setDays(record.getDays());
            result.setOldExpireDate(oldExpire);
            result.setNewExpireDate(newExpire);
            result.setUsedThisYear((int) countApproved(card.getId(), oldExpire.getYear()));
            result.setMaxTimesPerYear(configService.getInt("FREEZE.MAX_TIMES_PER_YEAR", 3));
            return result;
        });
    }

    /** 店长驳回。 */
    public FreezeRequest reject(Long freezeId, String reason, Long operatorId) {
        FreezeRequest record = require(freezeId);
        if (!"PENDING".equals(record.getStatus())) {
            throw new BizException(40900, "该申请当前状态不可审批（" + record.getStatus() + "）");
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
     * 提前解冻：只把「实际冻结天数」计入顺延，剩余天数退回。
     * 例：申请 12-11~12-20（10 天），12-15 解冻 → 实际 5 天，到期日只加 5。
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
        // 未来生效的冻结：实际冻结 0 天，全部天数退回
        long usedDays = today.isBefore(record.getStartDate())
                ? 0
                : ChronoUnit.DAYS.between(record.getStartDate(), today) + 1;
        int remainDays = (int) (record.getDays() - usedDays);
        if (remainDays <= 0) {
            throw new BizException(40900, "已无剩余冻结天数，无需解冻");
        }

        MemberCard card = cardMapper.selectById(record.getMemberCardId());
        return transactionTemplate.execute(status -> {
            LocalDate oldExpire = card.getExpireDate();
            LocalDate newExpire = oldExpire.minusDays(remainDays);

            freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                    .eq("id", freezeId)
                    .set("status", "UNFROZEN")
                    .set("end_date", today.isBefore(record.getStartDate())
                            ? record.getStartDate().minusDays(1)
                            : today.minusDays(1))
                    .set("days", usedDays));

            cardMapper.update(null, new UpdateWrapper<MemberCard>()
                    .eq("id", card.getId())
                    .set("expire_date", newExpire));

            auditService.record(operatorId, "FREEZE_UNFREEZE", "freeze_request", freezeId,
                    "cardId=" + card.getId() + ",usedDays=" + usedDays
                            + ",refundDays=" + remainDays + ",old=" + oldExpire + ",new=" + newExpire);

            FreezeResult result = new FreezeResult();
            result.setFreezeId(freezeId);
            result.setDays((int) usedDays);
            result.setOldExpireDate(oldExpire);
            result.setNewExpireDate(newExpire);
            result.setUsedThisYear((int) countApproved(card.getId(), oldExpire.getYear()));
            result.setMaxTimesPerYear(configService.getInt("FREEZE.MAX_TIMES_PER_YEAR", 3));
            return result;
        });
    }

    public List<FreezeRequest> pending() {
        LocalDate today = timeService.today();
        List<FreezeRequest> list = freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("status", "PENDING").orderByAsc("id"));
        // 申请截止日期已过还没审批：自动置为 REJECTED，避免店长把过期申请批准成“未来冻结”
        for (FreezeRequest record : list) {
            if (record.getEndDate() != null && record.getEndDate().isBefore(today)) {
                freezeMapper.update(null, new UpdateWrapper<FreezeRequest>()
                        .eq("id", record.getId())
                        .eq("status", "PENDING")
                        .set("status", "REJECTED")
                        .set("reject_reason", "申请已过期（截止日期 " + record.getEndDate() + "）")
                        .set("approved_at", timeService.now()));
                auditService.record(null, "FREEZE_EXPIRE", "freeze_request", record.getId(),
                        "endDate=" + record.getEndDate());
            }
        }
        return freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("status", "PENDING").orderByAsc("id"));
    }

    /** 已批准且尚未结束的冻结，供店长选择提前解冻。 */
    public List<FreezeRequest> active() {
        return freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("status", "APPROVED")
                .ge("end_date", timeService.today())
                .orderByAsc("start_date"));
    }

    public List<FreezeRequest> history(Long memberCardId, Long actorMemberId) {
        if (actorMemberId != null) {
            MemberCard card = cardMapper.selectById(memberCardId);
            if (card != null && !actorMemberId.equals(card.getMemberId())) {
                throw new BizException(40300, "无权查看他人的冻结记录");
            }
        }
        return freezeMapper.selectList(new QueryWrapper<FreezeRequest>()
                .eq("member_card_id", memberCardId).orderByDesc("id"));
    }

    private FreezeRequest require(Long freezeId) {
        FreezeRequest record = freezeMapper.selectById(freezeId);
        if (record == null) {
            throw new BizException(40400, "冻结申请不存在");
        }
        return record;
    }

    private long countApproved(Long cardId, int year) {
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_card_id", cardId)
                .eq("status", "APPROVED")
                .apply("YEAR(start_date) = {0}", year));
        return count == null ? 0 : count;
    }

    /** 区间交集：已有.start <= 新.end 且 已有.end >= 新.start（PENDING 与 APPROVED 都算占用）。 */
    private long countOverlap(Long cardId, LocalDate start, LocalDate end) {
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_card_id", cardId)
                .in("status", "PENDING", "APPROVED")
                .le("start_date", end)
                .ge("end_date", start));
        return count == null ? 0 : count;
    }

    private FreezeRequest newRequest(MemberCard card, LocalDate start, LocalDate end, int days, Long operatorId) {
        FreezeRequest record = new FreezeRequest();
        record.setMemberCardId(card.getId());
        record.setMemberId(card.getMemberId());
        record.setStartDate(start);
        record.setEndDate(end);
        record.setDays(days);
        // 红线：所有"当前时间"必须走 TimeService，否则模拟时钟下留痕时间对不上
        record.setAppliedAt(timeService.now());
        return record;
    }

    /** 校验不通过时也写一条 REJECTED 留痕，便于演示 V4 的证据。 */
    private BizException reject(MemberCard card, LocalDate start, LocalDate end, int days,
                                Long operatorId, String reason) {
        FreezeRequest record = newRequest(card, start, end, days, operatorId);
        record.setStatus("REJECTED");
        record.setRejectReason(reason);
        freezeMapper.insert(record);
        auditService.record(operatorId, "FREEZE_REJECT", "freeze_request", record.getId(),
                "cardId=" + card.getId() + ",reason=" + reason);
        return new BizException(40900, reason);
    }
}
