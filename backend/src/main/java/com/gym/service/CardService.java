package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.domain.CardPolicy;
import com.gym.dto.CardIssueRequest;
import com.gym.entity.CardType;
import com.gym.entity.Member;
import com.gym.entity.MemberCard;
import com.gym.mapper.CardTypeMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberMapper;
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

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CardService.class);

    public CardService(MemberCardMapper cardMapper, CardTypeMapper cardTypeMapper,
                       MemberMapper memberMapper, TimeService timeService,
                       CommissionService commissionService, AuditService auditService) {
        this.cardMapper = cardMapper;
        this.cardTypeMapper = cardTypeMapper;
        this.memberMapper = memberMapper;
        this.timeService = timeService;
        this.commissionService = commissionService;
        this.auditService = auditService;
    }

    @Transactional
    public MemberCard issue(CardIssueRequest req, Long operatorId) {
        Member member = memberMapper.selectById(req.getMemberId());
        if (member == null) {
            throw new BizException(40400, "会员不存在");
        }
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
        // 快照：之后改卡类型不影响这张卡
        card.setDiscountRate(type.getDiscountRate());
        card.setSinglePrice(type.getSinglePrice());
        card.setVersion(0);
        card.setDeleted(0);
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
        return cardMapper.selectList(new QueryWrapper<MemberCard>()
                .eq("member_id", memberId).orderByDesc("id"));
    }

    public List<CardType> types() {
        return cardTypeMapper.selectList(new QueryWrapper<CardType>()
                .eq("status", 1).orderByAsc("id"));
    }

    private String nextCardNo() {
        Long n = cardMapper.selectCount(null);
        return String.format("MK%04d", (n == null ? 0 : n) + 1);
    }
}
