package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.Coach;
import com.gym.entity.CoachNotice;
import com.gym.entity.Commission;
import com.gym.entity.SalarySlip;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.CoachNoticeMapper;
import com.gym.mapper.CommissionMapper;
import com.gym.mapper.SalarySlipMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度工资结算单（新增功能）。
 *
 * 从 commission 表按「教练 + 期间」汇总：销售基数、销售提成、上课提成，
 * 生成 DRAFT 工资单；店长锁定后变 LOCKED，再次生成不会覆盖已锁定的单。
 */
@Service
public class SalaryService {

    private static final Logger log = LoggerFactory.getLogger(SalaryService.class);
    private static final DateTimeFormatter PERIOD = DateTimeFormatter.ofPattern("yyyy-MM");

    private final SalarySlipMapper slipMapper;
    private final CommissionMapper commissionMapper;
    private final CoachMapper coachMapper;
    private final CoachNoticeMapper coachNoticeMapper;
    private final AuditService auditService;
    private final TimeService timeService;

    public SalaryService(SalarySlipMapper slipMapper, CommissionMapper commissionMapper,
                         CoachMapper coachMapper, CoachNoticeMapper coachNoticeMapper,
                         AuditService auditService, TimeService timeService) {
        this.slipMapper = slipMapper;
        this.commissionMapper = commissionMapper;
        this.coachMapper = coachMapper;
        this.coachNoticeMapper = coachNoticeMapper;
        this.auditService = auditService;
        this.timeService = timeService;
    }

    /** 生成/刷新某期间的工资单（已锁定的单跳过）。 */
    @Transactional
    public Map<String, Object> generate(String period, Long operatorId) {
        String p = normalize(period);
        int created = 0;
        int updated = 0;
        int skipped = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (Coach coach : coachMapper.selectList(new QueryWrapper<Coach>())) {
            List<Commission> rows = commissionMapper.selectList(new QueryWrapper<Commission>()
                    .eq("coach_id", coach.getId()).eq("period", p));
            BigDecimal salesBase = BigDecimal.ZERO;
            BigDecimal salesCommission = BigDecimal.ZERO;
            BigDecimal teaching = BigDecimal.ZERO;
            for (Commission row : rows) {
                BigDecimal amount = row.getAmount() == null ? BigDecimal.ZERO : row.getAmount();
                if ("SALE".equals(row.getType()) || "SALES".equals(row.getType())) {
                    salesCommission = salesCommission.add(amount);
                    BigDecimal base = row.getBaseAmount() == null ? BigDecimal.ZERO : row.getBaseAmount();
                    salesBase = salesBase.add(base);
                } else if ("TEACHING".equals(row.getType())) {
                    teaching = teaching.add(amount);
                }
            }
            if (rows.isEmpty()) {
                continue;
            }

            SalarySlip slip = slipMapper.selectOne(new QueryWrapper<SalarySlip>()
                    .eq("coach_id", coach.getId()).eq("period", p).last("limit 1"));
            if (slip != null && "LOCKED".equals(slip.getStatus())) {
                skipped++;
                totalAmount = totalAmount.add(slip.getTotal());
                continue;
            }
            BigDecimal deduction = slip == null || slip.getDeduction() == null
                    ? BigDecimal.ZERO : slip.getDeduction();
            BigDecimal total = salesCommission.add(teaching).subtract(deduction)
                    .setScale(2, RoundingMode.HALF_UP);

            if (slip == null) {
                slip = new SalarySlip();
                slip.setCoachId(coach.getId());
                slip.setPeriod(p);
                slip.setSalesBase(salesBase.setScale(2, RoundingMode.HALF_UP));
                slip.setSalesCommission(salesCommission.setScale(2, RoundingMode.HALF_UP));
                slip.setTeachingCommission(teaching.setScale(2, RoundingMode.HALF_UP));
                slip.setDeduction(deduction.setScale(2, RoundingMode.HALF_UP));
                slip.setTotal(total);
                slip.setStatus("DRAFT");
                slipMapper.insert(slip);
                created++;
            } else {
                slipMapper.update(null, new UpdateWrapper<SalarySlip>()
                        .eq("id", slip.getId()).eq("status", "DRAFT")
                        .set("sales_base", salesBase.setScale(2, RoundingMode.HALF_UP))
                        .set("sales_commission", salesCommission.setScale(2, RoundingMode.HALF_UP))
                        .set("teaching_commission", teaching.setScale(2, RoundingMode.HALF_UP))
                        .set("total", total));
                updated++;
            }
            totalAmount = totalAmount.add(total);
        }

        auditService.record(operatorId, "SALARY_GENERATE", "salary_slip", null,
                "period=" + p + ",created=" + created + ",updated=" + updated + ",skipped=" + skipped);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("period", p);
        result.put("created", created);
        result.put("updated", updated);
        result.put("skipped", skipped);
        result.put("totalAmount", totalAmount.setScale(2, RoundingMode.HALF_UP));
        log.info("工资单生成 period={} created={} updated={} skipped={}", p, created, updated, skipped);
        return result;
    }

    public List<Map<String, Object>> list(String period) {
        String p = normalize(period);
        List<SalarySlip> slips = slipMapper.selectList(new QueryWrapper<SalarySlip>()
                .eq("period", p).orderByAsc("coach_id"));
        List<Map<String, Object>> list = new java.util.ArrayList<>();
        for (SalarySlip slip : slips) {
            Coach coach = coachMapper.selectById(slip.getCoachId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("slip", slip);
            item.put("coachName", coach == null ? "-" : coach.getName());
            item.put("coachNo", coach == null ? "-" : coach.getCoachNo());
            list.add(item);
        }
        return list;
    }

    public List<SalarySlip> byCoach(Long coachId, String period) {
        return slipMapper.selectList(new QueryWrapper<SalarySlip>()
                .eq("coach_id", coachId).eq("period", normalize(period))
                .orderByDesc("id"));
    }

    /** 店长调整扣款：只允许 DRAFT，金额不小于 0，合计按提交/上课提成减扣款重算。 */
    public SalarySlip adjustDeduction(Long slipId, BigDecimal amount, String reason, Long operatorId) {
        if (amount == null || amount.signum() < 0) {
            throw new BizException(40000, "扣款金额不能小于 0");
        }
        SalarySlip slip = slipMapper.selectById(slipId);
        if (slip == null) {
            throw new BizException(40400, "工资单不存在");
        }
        if ("LOCKED".equals(slip.getStatus())) {
            throw new BizException(40900, "工资单已锁定，不能调整扣款");
        }
        BigDecimal deduction = amount.setScale(2, RoundingMode.HALF_UP);
        String reasonText = reason == null || reason.isBlank() ? "店长调整" : reason.trim();
        if (reasonText.length() > 200) {
            reasonText = reasonText.substring(0, 200);
        }
        BigDecimal total = slip.getSalesCommission().add(slip.getTeachingCommission())
                .subtract(deduction).setScale(2, RoundingMode.HALF_UP);
        int rows = slipMapper.update(null, new UpdateWrapper<SalarySlip>()
                .eq("id", slipId).eq("status", "DRAFT")
                .set("deduction", deduction)
                .set("deduction_reason", reasonText)
                .set("total", total));
        if (rows == 0) {
            throw new BizException(40900, "工资单已锁定或状态已变化，请刷新后重试");
        }
        // 给教练发站内提醒，教练可在“我的通知”和“我的工资单”看到扣款及原因
        CoachNotice notice = new CoachNotice();
        notice.setCoachId(slip.getCoachId());
        notice.setType("SALARY_DEDUCTION");
        notice.setTitle("工资扣款提醒");
        notice.setContent("您的 " + slip.getPeriod() + " 工资单扣款调整为 "
                + deduction.toPlainString() + " 元，原因：" + reasonText
                + "；当前应发合计 " + total.toPlainString() + " 元。");
        notice.setRelatedId(slipId);
        notice.setIsRead(0);
        notice.setCreatedAt(timeService.now());
        coachNoticeMapper.insert(notice);
        auditService.record(operatorId, "SALARY_DEDUCTION", "salary_slip", slipId,
                "period=" + slip.getPeriod() + ",coachId=" + slip.getCoachId()
                        + ",deduction=" + deduction.toPlainString()
                        + ",reason=" + reasonText);
        return slipMapper.selectById(slipId);
    }

    public SalarySlip lock(Long slipId, Long operatorId) {
        SalarySlip slip = slipMapper.selectById(slipId);
        if (slip == null) {
            throw new BizException(40400, "工资单不存在");
        }
        if (!"DRAFT".equals(slip.getStatus())) {
            throw new BizException(40900, "该工资单已锁定，不能重复锁定");
        }
        slipMapper.update(null, new UpdateWrapper<SalarySlip>()
                .eq("id", slipId).eq("status", "DRAFT")
                .set("status", "LOCKED").set("locked_by", operatorId)
                .set("locked_at", timeService.now()));
        auditService.record(operatorId, "SALARY_LOCK", "salary_slip", slipId,
                "period=" + slip.getPeriod() + ",coachId=" + slip.getCoachId());
        return slipMapper.selectById(slipId);
    }

    /** 工资单 CSV：一人一行，末行合计。 */
    public String exportCsv(String period) {
        String p = normalize(period);
        StringBuilder csv = new StringBuilder();
        csv.append("教练工号,教练姓名,期间,销售基数,销售提成,上课提成,扣款,扣款原因,提成合计,状态\n");
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> item : list(p)) {
            SalarySlip slip = (SalarySlip) item.get("slip");
            csv.append(item.get("coachNo")).append(',')
                    .append(item.get("coachName")).append(',')
                    .append(slip.getPeriod()).append(',')
                    .append(money(slip.getSalesBase())).append(',')
                    .append(money(slip.getSalesCommission())).append(',')
                    .append(money(slip.getTeachingCommission())).append(',')
                    .append(money(slip.getDeduction())).append(',')
                    .append(csv(slip.getDeductionReason())).append(',')
                    .append(money(slip.getTotal())).append(',')
                    .append("LOCKED".equals(slip.getStatus()) ? "已锁定" : "草稿").append('\n');
            total = total.add(slip.getTotal() == null ? BigDecimal.ZERO : slip.getTotal());
        }
        csv.append("合计,,,,,,,,").append(total.setScale(2, RoundingMode.HALF_UP).toPlainString()).append(",\n");
        return csv.toString();
    }

    private String normalize(String period) {
        if (period == null || period.isBlank()) {
            return timeService.now().format(PERIOD);
        }
        if (!period.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new BizException(40000, "期间格式应为 yyyy-MM，月份 01~12");
        }
        return period;
    }

    private String money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** CSV 字段转义：含逗号/引号/换行时加引号。 */
    private String csv(String value) {
        if (value == null) return "";
        String v = value.replace("\"", "\"\"");
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            return "\"" + v + "\"";
        }
        return v;
    }
}
