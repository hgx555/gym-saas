package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.config.TimeService;
import com.gym.entity.Booking;
import com.gym.entity.Coach;
import com.gym.entity.Commission;
import com.gym.entity.MemberCard;
import com.gym.mapper.BizReminderMapper;
import com.gym.mapper.BookingMapper;
import com.gym.mapper.CheckinRecordMapper;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.CommissionMapper;
import com.gym.mapper.MemberCardMapper;
import com.gym.mapper.MemberMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 经营看板（新增模块，非任务书要求）。
 *
 * 一页给出店长最关心的几个数：今日售卡额、核销人次、新增会员、预约与完成、课时消耗、待处理提醒，
 * 外加近 7 日趋势与本月教练产能。只读，不写库。
 */
@Service
public class DashboardService {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM-dd");

    private final MemberMapper memberMapper;
    private final MemberCardMapper cardMapper;
    private final CheckinRecordMapper checkinMapper;
    private final BookingMapper bookingMapper;
    private final BizReminderMapper reminderMapper;
    private final CommissionMapper commissionMapper;
    private final CoachMapper coachMapper;
    private final com.gym.mapper.CourseCreditLedgerMapper ledgerMapper;
    private final SalesService salesService;
    private final TimeService timeService;

    public DashboardService(MemberMapper memberMapper, MemberCardMapper cardMapper,
                            CheckinRecordMapper checkinMapper,
                            BookingMapper bookingMapper, BizReminderMapper reminderMapper,
                            CommissionMapper commissionMapper, CoachMapper coachMapper,
                            com.gym.mapper.CourseCreditLedgerMapper ledgerMapper,
                            SalesService salesService,
                            TimeService timeService) {
        this.memberMapper = memberMapper;
        this.cardMapper = cardMapper;
        this.checkinMapper = checkinMapper;
        this.bookingMapper = bookingMapper;
        this.reminderMapper = reminderMapper;
        this.commissionMapper = commissionMapper;
        this.coachMapper = coachMapper;
        this.ledgerMapper = ledgerMapper;
        this.salesService = salesService;
        this.timeService = timeService;
    }

    public Map<String, Object> summary(String dateText) {
        LocalDate date = (dateText == null || dateText.isBlank())
                ? timeService.today() : LocalDate.parse(dateText);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("newMembers", countMember(date));
        data.put("cardsIssued", countCards(date));

        // 营业额统一走 SalesService，避免看板与营业记录页口径不一致
        Map<String, Object> revenue = salesService.summaryFor(date);
        data.put("cardSalesAmount", revenue.get("cardSalesAmount"));
        data.put("courseSalesAmount", revenue.get("courseSalesAmount"));
        data.put("rechargeAmount", revenue.get("rechargeAmount"));
        data.put("totalRevenue", revenue.get("totalRevenue"));
        data.put("courseLessonsSold", revenue.get("courseLessonsSold"));

        data.put("checkins", countCheckin(date));
        data.put("bookingsCreated", countBookingCreated(date));
        data.put("lessonsCompleted", countCompleted(date));
        data.put("creditsConsumed", countCreditConsumed(date));
        data.put("remindersPending", countPendingReminders());
        data.put("trend", trend(date, 7));
        data.put("coachRanking", coachRanking(date));
        return data;
    }

    private long countMember(LocalDate date) {
        Long n = memberMapper.selectCount(new QueryWrapper<com.gym.entity.Member>()
                .apply("DATE(created_at) = {0}", date));
        return n == null ? 0 : n;
    }

    private long countCards(LocalDate date) {
        Long n = cardMapper.selectCount(new QueryWrapper<MemberCard>()
                .apply("DATE(created_at) = {0}", date));
        return n == null ? 0 : n;
    }

    private long countCheckin(LocalDate date) {
        Long n = checkinMapper.selectCount(new QueryWrapper<com.gym.entity.CheckinRecord>()
                .apply("DATE(checkin_at) = {0}", date));
        return n == null ? 0 : n;
    }

    private long countBookingCreated(LocalDate date) {
        Long n = bookingMapper.selectCount(new QueryWrapper<Booking>()
                .apply("DATE(created_at) = {0}", date));
        return n == null ? 0 : n;
    }

    private long countCompleted(LocalDate date) {
        Long n = bookingMapper.selectCount(new QueryWrapper<Booking>()
                .eq("status", "COMPLETED")
                .apply("DATE(class_start_at) = {0}", date));
        return n == null ? 0 : n;
    }

    /** 今日消耗课时 = 当天课时流水中负数的绝对值之和。 */
    private long countCreditConsumed(LocalDate date) {
        List<com.gym.entity.CourseCreditLedger> rows = ledgerMapper.selectList(
                new QueryWrapper<com.gym.entity.CourseCreditLedger>()
                        .lt("change_amount", 0)
                        .ne("reason", "ACCOUNT_CANCELLED")
                        .apply("DATE(created_at) = {0}", date));
        long total = 0;
        for (com.gym.entity.CourseCreditLedger row : rows) {
            if (row.getChangeAmount() != null) {
                total += Math.abs(row.getChangeAmount());
            }
        }
        return total;
    }

    private long countPendingReminders() {
        Long n = reminderMapper.selectCount(new QueryWrapper<com.gym.entity.BizReminder>()
                .eq("handled", 0));
        return n == null ? 0 : n;
    }

    private List<Map<String, Object>> trend(LocalDate endDate, int days) {
        LocalDate from = endDate.minusDays(days - 1L);
        // 两条聚合 SQL 取回整段区间，避免“每天两次查询”的 N+1
        Map<String, Long> checkinByDay = new LinkedHashMap<>();
        for (Map<String, Object> row : checkinMapper.countByDay(from.atStartOfDay())) {
            checkinByDay.put(String.valueOf(row.get("d")), Long.valueOf(String.valueOf(row.get("c"))));
        }
        Map<String, String> salesByDay = new LinkedHashMap<>();
        for (Map<String, Object> row : cardMapper.salesByDay(from.atStartOfDay())) {
            salesByDay.put(String.valueOf(row.get("d")), String.valueOf(row.get("s")));
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            LocalDate d = from.plusDays(i);
            String key = d.toString();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", d.format(MD));
            item.put("checkins", checkinByDay.getOrDefault(key, 0L));
            item.put("salesAmount", formatAmount(salesByDay.get(key)));
            list.add(item);
        }
        return list;
    }

    private String formatAmount(String raw) {
        if (raw == null || raw.isBlank() || "null".equals(raw)) {
            return "0.00";
        }
        return new BigDecimal(raw).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    /** 本月教练产能：完成课时数 + 上课提成；全部教练都列出，没有数据也显示 0。 */
    private List<Map<String, Object>> coachRanking(LocalDate date) {
        String period = date.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        List<Commission> rows = commissionMapper.selectList(new QueryWrapper<Commission>()
                .eq("type", "TEACHING")
                .eq("period", period));
        Map<Long, BigDecimal> sums = new LinkedHashMap<>();
        for (Commission c : rows) {
            sums.merge(c.getCoachId(), c.getAmount() == null ? BigDecimal.ZERO : c.getAmount(), BigDecimal::add);
        }

        Map<Long, Long> completed = new LinkedHashMap<>();
        Map<Long, java.util.Set<Long>> completedSessions = new LinkedHashMap<>();
        List<Booking> finished = bookingMapper.selectList(new QueryWrapper<Booking>()
                .eq("status", "COMPLETED")
                .apply("DATE_FORMAT(class_start_at, '%Y-%m') = {0}", period));
        for (Booking b : finished) {
            completed.merge(b.getCoachId(), 1L, Long::sum);
            completedSessions.computeIfAbsent(b.getCoachId(), k -> new java.util.HashSet<>())
                    .add(b.getSlotId());
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (Coach coach : coachMapper.selectList(new QueryWrapper<Coach>().isNull("cancelled_at").orderByAsc("id"))) {
            Map<String, Object> item = new LinkedHashMap<>();
            BigDecimal commission = sums.getOrDefault(coach.getId(), BigDecimal.ZERO);
            item.put("coachId", coach.getId());
            item.put("coachName", coach.getName());
            item.put("level", coach.getLevel());
            item.put("completedLessons", completed.getOrDefault(coach.getId(), 0L));
            item.put("completedSessions", completedSessions.getOrDefault(coach.getId(), java.util.Set.of()).size());
            item.put("teachingCommission",
                    commission.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
            list.add(item);
        }
        list.sort((a, b) -> {
            int byCommission = new BigDecimal(String.valueOf(b.get("teachingCommission")))
                    .compareTo(new BigDecimal(String.valueOf(a.get("teachingCommission"))));
            if (byCommission != 0) return byCommission;
            return Long.compare((Long) b.get("completedLessons"), (Long) a.get("completedLessons"));
        });
        return list;
    }
}
