package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.entity.FreezeRequest;
import com.gym.entity.MemberCard;
import com.gym.mapper.FreezeRequestMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.dto.FreezeApplyRequest;
import com.gym.dto.FreezeResult;
import com.gym.config.TimeService;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 会籍冻结与到期日顺延（UNIT-06，REQ-F-020～023）。
 *
 * 规则：每年最多 3 次、每次 1～30 天、区间不得重叠、第 4 次拒绝；
 * 顺延：expire_date += 实际冻结天数，原值保留在 original_expire_date。
 *
 * 被拒的申请也会写一条 REJECTED 记录留痕，因此校验放在事务之外，
 * 只有“通过”才进事务（插入 + 顺延要么都成、要么都不成）。
 */
@Service
public class FreezeService {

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

        return transactionTemplate.execute(status -> {
            LocalDate oldExpire = card.getExpireDate();
            LocalDate newExpire = oldExpire.plusDays(days);

            FreezeRequest record = newRequest(card, start, end, days, operatorId);
            record.setStatus("APPROVED");
            freezeMapper.insert(record);

            UpdateWrapper<MemberCard> update = new UpdateWrapper<MemberCard>()
                    .eq("id", card.getId())
                    .set("expire_date", newExpire)
                    .set("original_expire_date",
                            card.getOriginalExpireDate() == null ? oldExpire : card.getOriginalExpireDate());
            cardMapper.update(null, update);

            FreezeResult result = new FreezeResult();
            result.setFreezeId(record.getId());
            result.setDays(days);
            result.setOldExpireDate(oldExpire);
            result.setNewExpireDate(newExpire);
            result.setUsedThisYear((int) used + 1);
            result.setMaxTimesPerYear(maxTimes);
            auditService.record(operatorId, "FREEZE_APPROVE", "freeze_request", record.getId(),
                    "cardId=" + card.getId() + ",days=" + days + ",old=" + oldExpire + ",new=" + newExpire);
            return result;
        });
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

    private long countApproved(Long cardId, int year) {
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_card_id", cardId)
                .eq("status", "APPROVED")
                .apply("YEAR(start_date) = {0}", year));
        return count == null ? 0 : count;
    }

    /** 区间交集：已有.start <= 新.end 且 已有.end >= 新.start */
    private long countOverlap(Long cardId, LocalDate start, LocalDate end) {
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_card_id", cardId)
                .eq("status", "APPROVED")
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
        record.setApprovedBy(operatorId);
        record.setApprovedAt(timeService.now());
        return record;
    }

    /** 写一条被拒记录并返回待抛出的异常（不在事务内，保证留痕）。 */
    private BizException reject(MemberCard card, LocalDate start, LocalDate end, int days,
                                Long operatorId, String reason) {
        FreezeRequest record = newRequest(card, start, end, days, operatorId);
        record.setStatus("REJECTED");
        record.setRejectReason(reason);
        record.setApprovedBy(null);
        record.setApprovedAt(null);
        freezeMapper.insert(record);
        auditService.record(operatorId, "FREEZE_REJECT", "freeze_request", record.getId(),
                "cardId=" + card.getId() + ",reason=" + reason);
        return new BizException(40900, reason);
    }
}
