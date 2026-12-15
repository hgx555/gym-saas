package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.domain.CardPolicy;
import com.gym.dto.CardIssueRequest;
import com.gym.entity.CardType;
import com.gym.entity.FreezeRequest;
import com.gym.entity.Member;
import com.gym.entity.MemberCard;
import com.gym.mapper.CardTypeMapper;
import com.gym.mapper.FreezeRequestMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 卡类型与办卡（UNIT-05，REQ-F-001～005、REQ-F-060）。 */
@Service
public class CardService {

    private final MemberCardMapper cardMapper;
    private final CardTypeMapper cardTypeMapper;
    private final MemberMapper memberMapper;
    private final TimeService timeService;
    private final CommissionService commissionService;
    private final AuditService auditService;
    private final FreezeRequestMapper freezeMapper;
    private final FreezeGuardService freezeGuard;
    private final SysConfigService configService;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CardService.class);

    public CardService(MemberCardMapper cardMapper, CardTypeMapper cardTypeMapper,
                       MemberMapper memberMapper, TimeService timeService,
                       CommissionService commissionService, AuditService auditService,
                       FreezeRequestMapper freezeMapper, FreezeGuardService freezeGuard,
                       SysConfigService configService) {
        this.cardMapper = cardMapper;
        this.cardTypeMapper = cardTypeMapper;
        this.memberMapper = memberMapper;
        this.timeService = timeService;
        this.commissionService = commissionService;
        this.auditService = auditService;
        this.freezeMapper = freezeMapper;
        this.freezeGuard = freezeGuard;
        this.configService = configService;
    }

    @Transactional
    public MemberCard issue(CardIssueRequest req, Long operatorId) {
        Member member = memberMapper.selectById(req.getMemberId());
        if (member == null) {
            throw new BizException(40400, "会员不存在");
        }
        if (member.getCancelledAt() != null) {
            throw new BizException(40900, "该会员账号已注销，不能办卡");
        }
        freezeGuard.ensureNotFrozen(member.getId(), "办卡");
        CardType type = cardTypeMapper.selectById(req.getCardTypeId());
        if (type == null || type.getStatus() == null || type.getStatus() != 1) {
            throw new BizException(40400, "卡类型不存在或已停用");
        }

        LocalDate start;
        if (req.getStartDate() == null || req.getStartDate().isBlank()) {
            start = timeService.today();
        } else {
            try {
                start = LocalDate.parse(req.getStartDate().trim());
            } catch (Exception e) {
                throw new BizException(40000, "开始日期格式应为 yyyy-MM-dd");
            }
        }
        int validDays = type.getValidDays() == null ? 365 : type.getValidDays();
        LocalDate expire = start.plusDays(validDays);

        MemberCard card = new MemberCard();
        card.setCardNo(nextCardNo());
        card.setMemberId(member.getId());
        card.setCardTypeId(type.getId());
        card.setCategory(type.getCategory());
        card.setStatus("ACTIVE");
        card.setStartDate(start);
        card.setExpireDate(expire);
        card.setOriginalExpireDate(expire);
        if (CardPolicy.CATEGORY_COUNT.equals(type.getCategory())) {
            card.setRemainTimes(type.getTotalTimes());
        }
        if (CardPolicy.CATEGORY_VALUE.equals(type.getCategory())) {
            card.setBalance(type.getPrice());
        }
        // 快照：之后改卡类型/折扣配置不影响这张卡。
        // 储值卡折扣由店长在参数配置页维护（CARD.VALUE_DISCOUNT，默认 0.80）；
        // 缺省或非法时沿用卡种上的 discount_rate，保证老库（无该键）行为不变。
        BigDecimal discountRate = CardPolicy.CATEGORY_VALUE.equals(type.getCategory())
                ? effectiveValueDiscount(type)
                : type.getDiscountRate();
        card.setDiscountRate(discountRate == null ? BigDecimal.ONE : discountRate);
        card.setSinglePrice(type.getSinglePrice());
        // 成交金额快照：营业记录/看板按办卡时的价格统计，后续改卡种价格不影响历史营业额
        card.setSaleAmount(type.getPrice() == null
                ? BigDecimal.ZERO
                : type.getPrice().setScale(2, RoundingMode.HALF_UP));
        card.setVersion(0);
        card.setDeleted(0);
        // 看板按业务日期聚合售卡金额；不能依赖数据库真实 CURRENT_TIMESTAMP，
        // 否则 mock 时钟 2026-12-01 与真实日期 2026-12-11 对不上，看板会显示 0。
        card.setCreatedAt(timeService.now());
        cardMapper.insert(card);

        // 售卡提成：云端计算，失败只告警不阻塞办卡（REQ-RULE-09 不允许用本地估算兜底）
        if (req.getCoachId() != null && type.getPrice() != null && type.getPrice().signum() > 0) {
            try {
                commissionService.recordSale(req.getCoachId(), card.getId(), type.getPrice());
            } catch (RuntimeException e) {
                log.warn("售卡提成计算失败 cardNo={} coachId={}：{}", card.getCardNo(), req.getCoachId(), e.getMessage());
            }
        }
        auditService.record(operatorId, "CARD_ISSUE", "member_card", card.getId(),
                "cardNo=" + card.getCardNo() + ",memberId=" + card.getMemberId()
                        + ",category=" + card.getCategory() + ",expire=" + card.getExpireDate());
        return card;
    }

    public MemberCard requireByCardNo(String cardNo) {
        MemberCard card = cardMapper.selectOne(new QueryWrapper<MemberCard>()
                .eq("card_no", cardNo.trim()).last("limit 1"));
        if (card == null) {
            throw new BizException(40400, "卡号不存在");
        }
        return card;
    }

    public List<MemberCard> byMember(Long memberId) {
        List<MemberCard> list = cardMapper.selectList(new QueryWrapper<MemberCard>()
                .eq("member_id", memberId).orderByDesc("id"));
        list.forEach(this::applyEffectiveFreezeStatus);
        return list;
    }

    /**
     * 展示层“生效状态”：数据库 status 仍保持 ACTIVE，
     * 但当天命中 APPROVED 冻结区间时，返回给页面显示 FROZEN。
     * 这样不需要每日定时任务改状态，也不会把未来才生效的冻结提前显示。
     */
    public void applyEffectiveFreezeStatus(MemberCard card) {
        if (card == null) return;
        LocalDate today = timeService.today();
        Long frozen = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", card.getMemberId())
                .eq("status", "APPROVED")
                .le("start_date", today)
                .ge("end_date", today));
        if (frozen != null && frozen > 0) {
            if ("ACTIVE".equals(card.getStatus())) card.setStatus("FROZEN");
        } else if ("FROZEN".equals(card.getStatus())) {
            // 冻结已结束/已解冻：展示回正常；REFUNDED/LOST/USED_UP 等状态不动
            card.setStatus("ACTIVE");
        }
    }

    public List<CardType> types() {
        List<CardType> list = cardTypeMapper.selectList(new QueryWrapper<CardType>()
                .eq("status", 1).orderByAsc("id"));
        // 办卡页展示的折扣要与实际办卡时一致：储值卡取店长当前配置，而不是 card_type 里的初始值
        for (CardType type : list) {
            if (CardPolicy.CATEGORY_VALUE.equals(type.getCategory())) {
                type.setDiscountRate(effectiveValueDiscount(type));
            }
        }
        return list;
    }

    /** 储值卡生效折扣：优先取店长配置 CARD.VALUE_DISCOUNT，缺省/非法时回退卡种配置。 */
    private BigDecimal effectiveValueDiscount(CardType type) {
        BigDecimal fallback = type.getDiscountRate() == null ? BigDecimal.ONE : type.getDiscountRate();
        BigDecimal configured = configService.getDecimal("CARD.VALUE_DISCOUNT", fallback);
        if (configured != null && configured.compareTo(BigDecimal.ZERO) > 0
                && configured.compareTo(BigDecimal.ONE) <= 0) {
            return configured;
        }
        log.warn("CARD.VALUE_DISCOUNT={} 无效（需 0<折扣<=1），沿用卡种折扣 {}", configured, fallback);
        return fallback;
    }

    private String nextCardNo() {
        Long n = cardMapper.selectCount(null);
        return String.format("MK%04d", (n == null ? 0 : n) + 1);
    }
}
