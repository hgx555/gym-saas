package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.CreditGrantRequest;
import com.gym.entity.CourseCreditLedger;
import com.gym.service.CreditService;
import com.gym.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 课时台账（UNIT-09）。 */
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

    @Operation(summary = "课时余额（会员不传 memberId）")
    @GetMapping
    public R<Map<String, Object>> balance(@RequestParam(required = false) Long memberId,
                                          HttpServletRequest request) {
        Long target = currentUser.resolveMemberId(request, memberId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("memberId", target);
        data.put("balance", creditService.balance(target));
        return R.ok(data);
    }

    @Operation(summary = "课时流水")
    @GetMapping("/ledger")
    public R<List<CourseCreditLedger>> ledger(@RequestParam(required = false) Long memberId,
                                              HttpServletRequest request) {
        Long target = currentUser.resolveMemberId(request, memberId);
        return R.ok(creditService.history(target));
    }

    @Operation(summary = "发放课时（店长，演示用）")
    @PostMapping("/grant")
    @RequireRole({"MANAGER"})
    public R<Map<String, Object>> grant(@Valid @RequestBody CreditGrantRequest req) {
        int after = creditService.change(req.getMemberId(), null, req.getCount(), "ADMIN_GRANT",
                req.getRemark() == null ? "店长发放" : req.getRemark());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("memberId", req.getMemberId());
        data.put("balance", after);
        return R.ok(data);
    }
}
