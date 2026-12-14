package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gym.client.CloudFunctionClient;
import com.gym.common.BizException;
import com.gym.common.TraceIdHolder;
import com.gym.config.TimeService;
import com.gym.entity.Booking;
import com.gym.entity.Coach;
import com.gym.entity.CoachSlot;
import com.gym.entity.Commission;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.CoachSlotMapper;
import com.gym.mapper.CommissionMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 提成落库与工资预览（UNIT-11，REQ-F-032～034）。
 *
 * 金额只取云端返回值；不提供任何手改入口（REQ-F-033）。
 * 导出暂缺，等格式拍板（见详细设计附录 E 第 6 条）。
 */
@Service
public class CommissionService {

    private static final DateTimeFormatter PERIOD = DateTimeFormatter.ofPattern("yyyy-MM");

    private final CommissionMapper commissionMapper;
    private final CoachMapper coachMapper;
    private final com.gym.mapper.BookingMapper bookingMapper;
    private final CoachSlotMapper slotMapper;
    private final CloudFunctionClient cloudClient;
    private final SysConfigService configService;
    private final TimeService timeService;
    private final ObjectMapper objectMapper;

    public CommissionService(CommissionMapper commissionMapper, CoachMapper coachMapper,
                             com.gym.mapper.BookingMapper bookingMapper, CoachSlotMapper slotMapper,
                             CloudFunctionClient cloudClient, SysConfigService configService,
                             TimeService timeService, ObjectMapper objectMapper) {
        this.commissionMapper = commissionMapper;
        this.coachMapper = coachMapper;
        this.bookingMapper = bookingMapper;
        this.slotMapper = slotMapper;
        this.cloudClient = cloudClient;
        this.configService = configService;
        this.timeService = timeService;
        this.objectMapper = objectMapper;
    }

    /** 售卡提成：金额 × 费率，由云端计算。 */
    public Commission recordSale(Long coachId, Long memberCardId, BigDecimal saleAmount) {
        BigDecimal rate = configService.getDecimal("COMMISSION.SALES_RATE", new BigDecimal("0.05"));

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "SALES");
        event.put("saleAmount", saleAmount.setScale(2, RoundingMode.HALF_UP).toPlainString());
        event.put("saleRate", rate.toPlainString());
        event.put("traceId", TraceIdHolder.get());

        JsonNode response = cloudClient.invokeCommission(event);

        Commission commission = new Commission();
        commission.setCoachId(coachId);
        commission.setType("SALE");
        commission.setBaseAmount(saleAmount.setScale(2, RoundingMode.HALF_UP));
        commission.setCoefficient(BigDecimal.ONE);
        commission.setSessions(0);
        commission.setAmount(new BigDecimal(response.path("salesCommission").asText("0")));
        commission.setPeriod(timeService.now().format(PERIOD));
        commission.setMemberCardId(memberCardId);
        commission.setSource(response.path("source").asText("HUAWEI_FUNCTIONGRAPH"));
        commission.setCloudTraceId(response.path("traceId").asText(null));
        commissionMapper.insert(commission);
        return commission;
    }

    /**
     * 上课提成：按班次记一次，课时费 × 系数 × 1 节。
     *
     * 多人班次不能按每个 COMPLETED 预约重复计提成；slot_id 唯一索引兜底并发。
     */
    public Commission recordTeachingSession(CoachSlot slot, Booking representative) {
        if (slot == null) {
            throw new BizException(40900, "缺少班次信息，无法计算上课提成");
        }
        Commission exists = commissionMapper.selectOne(new QueryWrapper<Commission>()
                .eq("slot_id", slot.getId())
                .eq("type", "TEACHING")
                .last("limit 1"));
        if (exists != null) {
            return exists;
        }

        Coach coach = coachMapper.selectById(slot.getCoachId());
        if (coach == null) {
            throw new BizException(40400, "教练不存在，无法计算提成");
        }

        BigDecimal defaultCoef = "SENIOR".equalsIgnoreCase(coach.getLevel())
                ? new BigDecimal("1.2") : new BigDecimal("1.0");
        BigDecimal coefficient = configService.getDecimal(
                "COMMISSION.COEF." + coach.getLevel().toUpperCase(), defaultCoef);

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "TEACHING");
        event.put("coachLevel", coach.getLevel().toUpperCase());
        event.put("hourlyFee", coach.getHourlyFee().setScale(2, RoundingMode.HALF_UP).toPlainString());
        event.put("sessions", 1);
        event.put("coefficient", coefficient.toPlainString());
        event.put("traceId", TraceIdHolder.get());

        JsonNode response = cloudClient.invokeCommission(event);

        Commission commission = new Commission();
        commission.setCoachId(coach.getId());
        commission.setType("TEACHING");
        commission.setBaseAmount(coach.getHourlyFee().setScale(2, RoundingMode.HALF_UP));
        commission.setCoefficient(coefficient);
        commission.setSessions(1);
        commission.setAmount(new BigDecimal(response.path("teachingCommission").asText("0")));
        commission.setPeriod(timeService.now().format(PERIOD));
        commission.setBookingId(representative == null ? null : representative.getId());
        commission.setSlotId(slot.getId());
        commission.setSource(response.path("source").asText("HUAWEI_FUNCTIONGRAPH"));
        commission.setCloudTraceId(response.path("traceId").asText(null));
        try {
            commissionMapper.insert(commission);
            return commission;
        } catch (DuplicateKeyException e) {
            Commission existing = commissionMapper.selectOne(new QueryWrapper<Commission>()
                    .eq("slot_id", slot.getId()).eq("type", "TEACHING").last("limit 1"));
            if (existing != null) {
                return existing;
            }
            throw e;
        }
    }

    /** 兼容旧的单人确认入口：按班次查一次提成。 */
    public Commission recordTeaching(Booking booking) {
        CoachSlot slot = slotMapper.selectById(booking.getSlotId());
        return recordTeachingSession(slot, booking);
    }

    /**
     * 导出某教练的上课提成（REQ-F-024）：只取 TEACHING，逐笔一行，末行合计。
     *
     * 验收：100.00 × 1.2 × 3 节 → 3 行、每行 120.00、合计 360.00，与工资预览的上课提成一致。
     */
    public String exportTeachingCsv(Long coachId, String period) {
        String targetPeriod = (period == null || period.isBlank())
                ? timeService.now().format(PERIOD) : period;

        List<Commission> rows = commissionMapper.selectList(new QueryWrapper<Commission>()
                .eq("coach_id", coachId)
                .eq("period", targetPeriod)
                .eq("type", "TEACHING")
                .orderByAsc("id"));

        StringBuilder csv = new StringBuilder();
        csv.append("日期,课时费,系数,节数,提成\n");
        BigDecimal total = BigDecimal.ZERO;
        for (Commission row : rows) {
            // 日期取上课日期（booking.class_start_at），取不到再退回入库时间
            java.time.LocalDate lessonDate = null;
            if (row.getBookingId() != null) {
                com.gym.entity.Booking booking = bookingMapper.selectById(row.getBookingId());
                if (booking != null && booking.getClassStartAt() != null) {
                    lessonDate = booking.getClassStartAt().toLocalDate();
                }
            }
            if (lessonDate == null && row.getCreatedAt() != null) {
                lessonDate = row.getCreatedAt().toLocalDate();
            }
            csv.append(lessonDate == null ? "" : lessonDate.toString())
                    .append(',')
                    .append(row.getBaseAmount().setScale(2, RoundingMode.HALF_UP).toPlainString())
                    .append(',')
                    .append(row.getCoefficient().setScale(2, RoundingMode.HALF_UP).toPlainString())
                    .append(',')
                    .append(row.getSessions())
                    .append(',')
                    .append(row.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString())
                    .append('\n');
            total = total.add(row.getAmount());
        }
        csv.append("合计,,,,").append(total.setScale(2, RoundingMode.HALF_UP).toPlainString()).append('\n');
        return csv.toString();
    }

    /** 工资预览：只读，合计 = 销售提成 + 上课提成（两者都来自云端返回值）。 */
    public Map<String, Object> preview(Long coachId, String period) {
        String targetPeriod = (period == null || period.isBlank())
                ? timeService.now().format(PERIOD) : period;

        QueryWrapper<Commission> qw = new QueryWrapper<Commission>()
                .eq("coach_id", coachId)
                .eq("period", targetPeriod)
                .orderByAsc("id");
        List<Commission> rows = commissionMapper.selectList(qw);

        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal teaching = BigDecimal.ZERO;
        String lastTraceId = null;
        for (Commission row : rows) {
            if ("SALE".equals(row.getType())) {
                sales = sales.add(row.getAmount());
            } else if ("TEACHING".equals(row.getType())) {
                teaching = teaching.add(row.getAmount());
            }
            if (row.getCloudTraceId() != null) {
                lastTraceId = row.getCloudTraceId();
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("coachId", coachId);
        data.put("period", targetPeriod);
        data.put("rows", rows);
        data.put("salesCommission", sales.setScale(2, RoundingMode.HALF_UP).toPlainString());
        data.put("teachingCommission", teaching.setScale(2, RoundingMode.HALF_UP).toPlainString());
        data.put("total", sales.add(teaching).setScale(2, RoundingMode.HALF_UP).toPlainString());
        data.put("cloudTraceId", lastTraceId);
        data.put("editable", false);
        return data;
    }
}
