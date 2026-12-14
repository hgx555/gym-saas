package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.CoursePurchaseRequest;
import com.gym.entity.CoursePurchase;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CoursePurchaseService;
import com.gym.service.SalesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 营业记录与前台售课（任务书完成后的扩展功能）。
 *
 * 权限：
 * - 售课只允许前台（RECEPTION）；
 * - 营业记录由前台和店长查看，店长只读；
 * - 教练/会员不可访问。
 */
@Tag(name = "29-营业记录与售课")
@RestController
@RequestMapping("/api/sales")
public class SalesController {

    private final SalesService salesService;
    private final CoursePurchaseService purchaseService;

    public SalesController(SalesService salesService, CoursePurchaseService purchaseService) {
        this.salesService = salesService;
        this.purchaseService = purchaseService;
    }

    @Operation(summary = "营业记录：售卡/售课/充值明细与汇总（按天范围）")
    @GetMapping("/records")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<Map<String, Object>> records(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return R.ok(salesService.records(from, to));
    }

    @Operation(summary = "前台售课：手动单价 × 节数，不计教练销售提成")
    @PostMapping("/course-purchases")
    @RequireRole({"RECEPTION"})
    public R<CoursePurchase> purchase(
            @Valid @RequestBody CoursePurchaseRequest req,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(purchaseService.purchase(req, operatorId, idempotencyKey));
    }
}
