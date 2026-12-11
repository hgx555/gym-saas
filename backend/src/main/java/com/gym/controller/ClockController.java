package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.config.TimeService;
import com.gym.dto.ClockUpdateRequest;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模拟时钟的查看与切换（UNIT-02，REQ-F-042）。
 *
 * 仅店长可改；切换后全系统立即生效（内存态，重启回到 application.yml 的值）。
 */
@Tag(name = "02-模拟时钟")
@RestController
@RequestMapping("/api/admin/clock")
public class ClockController {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TimeService timeService;
    private final AuditService auditService;

    public ClockController(TimeService timeService, AuditService auditService) {
        this.timeService = timeService;
        this.auditService = auditService;
    }

    @Operation(summary = "查看当前时钟状态")
    @GetMapping
    public R<Map<String, Object>> current() {
        return R.ok(snapshot());
    }

    @Operation(summary = "切换 real / mock 并设置固定时间（仅店长）")
    @PutMapping
    @RequireRole({"MANAGER"})
    public R<Map<String, Object>> switchClock(@RequestBody ClockUpdateRequest req, HttpServletRequest request) {
        String before = timeService.modeName() + "/" + snapshot().get("currentTime");
        timeService.switchTo(req.getMode(), req.getFixedDatetime());
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        auditService.record(operatorId, "CLOCK_SWITCH", "gym_clock", null,
                "before=" + before + ",after=" + snapshot().get("mode") + "/" + snapshot().get("currentTime"));
        return R.ok(snapshot());
    }

    private Map<String, Object> snapshot() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", timeService.modeName());
        data.put("currentTime", timeService.now().format(FMT));
        // 精度到毫秒的基准，供前端每秒推进（currentTime 只有秒，推进会有不到 1 秒的偏差）
        data.put("epochMillis", timeService.now()
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        data.put("fixedDatetime", timeService.fixedDateTime() == null
                ? null
                : timeService.fixedDateTime().format(FMT));
        return data;
    }
}
