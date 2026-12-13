package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.SalarySlip;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CurrentUserService;
import com.gym.service.SalaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 月度工资结算单（新增功能）。 */
@Tag(name = "31-工资结算")
@RestController
@RequestMapping("/api/salary-slips")
public class SalaryController {

    private final SalaryService salaryService;
    private final CurrentUserService currentUser;

    public SalaryController(SalaryService salaryService, CurrentUserService currentUser) {
        this.salaryService = salaryService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "生成/刷新某期间工资单（店长）")
    @PostMapping("/generate")
    @RequireRole({"MANAGER"})
    public R<Map<String, Object>> generate(@RequestParam(required = false) String period,
                                           HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(salaryService.generate(period, operatorId));
    }

    @Operation(summary = "工资单列表（店长看全店）")
    @GetMapping
    @RequireRole({"MANAGER"})
    public R<List<Map<String, Object>>> list(@RequestParam(required = false) String period) {
        return R.ok(salaryService.list(period));
    }

    @Operation(summary = "我的工资单（教练）")
    @GetMapping("/mine")
    @RequireRole({"COACH"})
    public R<List<SalarySlip>> mine(@RequestParam(required = false) String period,
                                    HttpServletRequest request) {
        return R.ok(salaryService.byCoach(currentUser.requireCoachId(request), period));
    }

    @Operation(summary = "调整扣款（店长，仅草稿）")
    @PostMapping("/{id}/deduction")
    @RequireRole({"MANAGER"})
    public R<SalarySlip> deduction(@PathVariable Long id,
                                   @RequestBody com.gym.dto.SalaryDeductionRequest req,
                                   HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(salaryService.adjustDeduction(id, req.getAmount(), req.getReason(), operatorId));
    }

    @Operation(summary = "锁定工资单")
    @PostMapping("/{id}/lock")
    @RequireRole({"MANAGER"})
    public R<SalarySlip> lock(@PathVariable Long id, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(salaryService.lock(id, operatorId));
    }

    @Operation(summary = "导出工资单 CSV")
    @GetMapping(value = "/export", produces = "text/csv;charset=UTF-8")
    @RequireRole({"MANAGER"})
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String period) {
        String csv = salaryService.exportCsv(period);
        byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, result, 0, bom.length);
        System.arraycopy(body, 0, result, bom.length, body.length);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=salary-slips.csv")
                .body(result);
    }
}
