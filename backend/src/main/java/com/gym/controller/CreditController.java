package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.CourseCreditLedger;
import com.gym.service.CreditService;
import com.gym.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 课时台账（UNIT-09）。
 *
 * REQ-F-013：课时只随预约（−1）与按规定取消（+1）变化，**不提供任何直接改课时的接口**；
 * 演示用课时由 DataInitializer 在启动时内部发放，不经过 HTTP。
 */
@Tag(name = "16-课时")
@RestController
@RequestMapping("/api/credits")
public class CreditController {

    private final CreditService creditService;
    private final CurrentUserService currentUser;

    public CreditController(CreditService creditService, CurrentUserService currentUser) {
        this.creditService = creditService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "课时余额（会员不传 memberId；教练不参与）")
    @GetMapping
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<Map<String, Object>> balance(@RequestParam(required = false) Long memberId,
                                          HttpServletRequest request) {
        Long target = currentUser.resolveMemberId(request, memberId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("memberId", target);
        data.put("balance", creditService.balance(target));
        return R.ok(data);
    }

    @Operation(summary = "课时流水（会员不传 memberId；教练不参与）")
    @GetMapping("/ledger")
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<List<CourseCreditLedger>> ledger(@RequestParam(required = false) Long memberId,
                                              HttpServletRequest request) {
        Long target = currentUser.resolveMemberId(request, memberId);
        return R.ok(creditService.history(target));
    }
}
