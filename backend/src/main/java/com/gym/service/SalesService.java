package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.BalanceLedger;
import com.gym.entity.CardType;
import com.gym.entity.CoursePurchase;
import com.gym.entity.Member;
import com.gym.entity.MemberCard;
import com.gym.entity.SysUser;
import com.gym.mapper.BalanceLedgerMapper;
import com.gym.mapper.CardTypeMapper;
import com.gym.mapper.CoursePurchaseMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.SysUserMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 营业记录（扩展功能）。
 *
 * 营业额口径（按任务书完成后的扩展要求）：
 *   总营业额 = 售卡营业额 + 课时营业额 + 充值营业额
 *
 * 售卡按 member_card.sale_amount（办卡时快照；迁移前的老卡 sale_amount 为空，不计入营业额）；
 * 课时按 course_purchase.amount；充值按 balance_ledger 中 RECHARGE 的正数流水。
 * 查询范围为闭区间 [from, to]，精确到天；不扣减退卡/退款。
 */
@Service
public class SalesService {

    private final MemberCardMapper cardMapper;
    private final CardTypeMapper cardTypeMapper;
    private final MemberMapper memberMapper;
    private final CoursePurchaseMapper purchaseMapper;
    private final BalanceLedgerMapper ledgerMapper;
    private final SysUserMapper userMapper;
    private final TimeService timeService;

    public SalesService(MemberCardMapper cardMapper, CardTypeMapper cardTypeMapper,
                        MemberMapper memberMapper, CoursePurchaseMapper purchaseMapper,
                        BalanceLedgerMapper ledgerMapper, SysUserMapper userMapper,
                        TimeService timeService) {
        this.cardMapper = cardMapper;
        this.cardTypeMapper = cardTypeMapper;
        this.memberMapper = memberMapper;
        this.purchaseMapper = purchaseMapper;
        this.ledgerMapper = ledgerMapper;
        this.userMapper = userMapper;
        this.timeService = timeService;
    }

    /** 按天范围返回三类销售明细与汇总。 */
    public Map<String, Object> records(String fromText, String toText) {
        LocalDate[] range = parseRange(fromText, toText);
        LocalDate from = range[0];
        LocalDate to = range[1];
        LocalDateTime fromTime = from.atStartOfDay();
        LocalDateTime toTime = to.plusDays(1).atStartOfDay();

        List<Map<String, Object>> cardSales = cardSales(fromTime, toTime);
        List<Map<String, Object>> courseSales = courseSales(fromTime, toTime);
        List<Map<String, Object>> recharges = recharges(fromTime, toTime);

        BigDecimal cardTotal = sum(cardSales, "amount");
        BigDecimal courseTotal = sum(courseSales, "amount");
        BigDecimal rechargeTotal = sum(recharges, "amount");
        long lessonsSold = courseSales.stream()
                .mapToLong(row -> ((Number) row.get("lessons")).longValue())
                .sum();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("cardSalesAmount", money(cardTotal));
        summary.put("courseSalesAmount", money(courseTotal));
        summary.put("rechargeAmount", money(rechargeTotal));
        summary.put("totalRevenue", money(cardTotal.add(courseTotal).add(rechargeTotal)));
        summary.put("cardSalesCount", cardSales.size());
        summary.put("courseSalesCount", courseSales.size());
        summary.put("rechargeCount", recharges.size());
        summary.put("courseLessonsSold", lessonsSold);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", from.toString());
        data.put("to", to.toString());
        data.put("summary", summary);
        data.put("cardSales", cardSales);
        data.put("courseSales", courseSales);
        data.put("recharges", recharges);
        return data;
    }

    /** 店长看板用：单日三类营业额汇总。 */
    public Map<String, Object> summaryFor(LocalDate date) {
        Map<String, Object> data = records(date.toString(), date.toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) data.get("summary");
        return summary;
    }

    private List<Map<String, Object>> cardSales(LocalDateTime from, LocalDateTime to) {
        List<MemberCard> cards = cardMapper.selectList(new QueryWrapper<MemberCard>()
                .isNotNull("sale_amount")
                .ge("created_at", from)
                .lt("created_at", to)
                .orderByDesc("created_at")
                .orderByDesc("id"));
        Map<Long, Member> memberMap = members(cards.stream().map(MemberCard::getMemberId).toList());
        Map<Long, CardType> typeMap = cardTypes(cards.stream().map(MemberCard::getCardTypeId).toList());

        return cards.stream().map(card -> {
            Member member = memberMap.get(card.getMemberId());
            CardType type = typeMap.get(card.getCardTypeId());
            BigDecimal amount = card.getSaleAmount() == null
                    ? BigDecimal.ZERO : card.getSaleAmount();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", card.getId());
            row.put("createdAt", card.getCreatedAt());
            row.put("memberId", card.getMemberId());
            row.put("memberNo", member == null ? null : member.getMemberNo());
            row.put("memberName", member == null ? "未知会员" : member.getName());
            row.put("cardNo", card.getCardNo());
            row.put("cardTypeName", type == null ? "未知卡种" : type.getName());
            row.put("category", card.getCategory());
            row.put("amount", money(amount));
            return row;
        }).toList();
    }

    private List<Map<String, Object>> courseSales(LocalDateTime from, LocalDateTime to) {
        List<CoursePurchase> purchases = purchaseMapper.selectList(new QueryWrapper<CoursePurchase>()
                .ge("created_at", from)
                .lt("created_at", to)
                .orderByDesc("created_at")
                .orderByDesc("id"));
        Map<Long, Member> memberMap = members(
                purchases.stream().map(CoursePurchase::getMemberId).toList());
        Map<Long, SysUser> userMap = users(
                purchases.stream().map(CoursePurchase::getOperatorId).toList());

        return purchases.stream().map(purchase -> {
            Member member = memberMap.get(purchase.getMemberId());
            SysUser operator = userMap.get(purchase.getOperatorId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", purchase.getId());
            row.put("createdAt", purchase.getCreatedAt());
            row.put("memberId", purchase.getMemberId());
            row.put("memberNo", member == null ? null : member.getMemberNo());
            row.put("memberName", member == null ? "未知会员" : member.getName());
            row.put("lessons", purchase.getLessons());
            row.put("unitPrice", money(purchase.getUnitPrice()));
            row.put("amount", money(purchase.getAmount()));
            row.put("paymentMethod", purchase.getPaymentMethod());
            row.put("operatorName", operator == null ? "—" : operator.getRealName());
            row.put("remark", purchase.getRemark());
            return row;
        }).toList();
    }

    private List<Map<String, Object>> recharges(LocalDateTime from, LocalDateTime to) {
        List<BalanceLedger> ledgers = ledgerMapper.selectList(new QueryWrapper<BalanceLedger>()
                .eq("type", "RECHARGE")
                .ge("created_at", from)
                .lt("created_at", to)
                .orderByDesc("created_at")
                .orderByDesc("id"));
        Map<Long, MemberCard> cardMap = cards(
                ledgers.stream().map(BalanceLedger::getMemberCardId).toList());
        Map<Long, Member> memberMap = members(
                ledgers.stream().map(BalanceLedger::getMemberId).toList());
        Map<Long, SysUser> userMap = users(
                ledgers.stream().map(BalanceLedger::getOperatorId).toList());

        return ledgers.stream().map(ledger -> {
            MemberCard card = cardMap.get(ledger.getMemberCardId());
            Member member = memberMap.get(ledger.getMemberId());
            SysUser operator = userMap.get(ledger.getOperatorId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", ledger.getId());
            row.put("createdAt", ledger.getCreatedAt());
            row.put("memberId", ledger.getMemberId());
            row.put("memberNo", member == null ? null : member.getMemberNo());
            row.put("memberName", member == null ? "未知会员" : member.getName());
            row.put("cardNo", card == null ? "—" : card.getCardNo());
            row.put("amount", money(ledger.getChangeAmount()));
            row.put("operatorName", operator == null ? "—" : operator.getRealName());
            row.put("remark", ledger.getRemark());
            return row;
        }).toList();
    }

    private LocalDate[] parseRange(String fromText, String toText) {
        LocalDate today = timeService.today();
        LocalDate from = parseDate(fromText, "开始日期", today);
        LocalDate to = parseDate(toText, "结束日期", today);
        if (from.isAfter(to)) {
            throw new BizException(40000, "开始日期不能晚于结束日期");
        }
        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw new BizException(40000, "单次最多查询 366 天");
        }
        return new LocalDate[]{from, to};
    }

    private LocalDate parseDate(String text, String label, LocalDate fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(40000, label + "格式应为 yyyy-MM-dd");
        }
    }

    private Map<Long, Member> members(Collection<Long> ids) {
        Set<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return Map.of();
        }
        return memberMapper.selectBatchIds(clean).stream()
                .collect(Collectors.toMap(Member::getId, Function.identity()));
    }

    private Map<Long, CardType> cardTypes(Collection<Long> ids) {
        Set<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return Map.of();
        }
        return cardTypeMapper.selectBatchIds(clean).stream()
                .collect(Collectors.toMap(CardType::getId, Function.identity()));
    }

    private Map<Long, MemberCard> cards(Collection<Long> ids) {
        Set<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return Map.of();
        }
        return cardMapper.selectBatchIds(clean).stream()
                .collect(Collectors.toMap(MemberCard::getId, Function.identity()));
    }

    private Map<Long, SysUser> users(Collection<Long> ids) {
        Set<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(clean).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity()));
    }

    private Set<Long> cleanIds(Collection<Long> ids) {
        return ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private BigDecimal sum(List<Map<String, Object>> rows, String key) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> row : rows) {
            Object value = row.get(key);
            if (value != null) {
                total = total.add(new BigDecimal(String.valueOf(value)));
            }
        }
        return total;
    }

    private String money(BigDecimal value) {
        BigDecimal amount = value == null ? BigDecimal.ZERO : value;
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
