package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.CheckinRequest;
import com.gym.dto.CheckinResult;
import com.gym.entity.CheckinRecord;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CheckinService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 入场核销（UNIT-07）。 */
@Tag(name = "12-入场核销")
@RestController
@RequestMapping("/api/checkin")
public class CheckinController {

    private final CheckinService checkinService;

    public CheckinController(CheckinService checkinService) {
        this.checkinService = checkinService;
    }

    @Operation(summary = "核销入场，必须带 Idempotency-Key")
    @PostMapping
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<CheckinResult> checkIn(@Valid @RequestBody CheckinRequest req,
                                    @RequestHeader("Idempotency-Key") String idempotencyKey,
                                    HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(checkinService.checkIn(req.getCardNo(), idempotencyKey, operatorId));
    }

    @Operation(summary = "入场流水")
    @GetMapping("/records")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<List<CheckinRecord>> records(@RequestParam(required = false) Long memberId) {
        return R.ok(checkinService.records(memberId));
    }
}
