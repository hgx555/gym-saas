package com.gym.controller;

import com.gym.common.R;
import com.gym.config.TimeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 冒烟测试接口。前端首页调它，用来验证「浏览器 → 后端 → 统一响应体」整条链路。
 */
@Tag(name = "00-健康检查")
@RestController
@RequestMapping("/api")
public class HealthController {

    private final TimeService timeService;

    public HealthController(TimeService timeService) {
        this.timeService = timeService;
    }

    @Operation(summary = "健康检查，返回后端时间与时钟模式")
    @GetMapping("/health")
    public R<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("app", "gym-backend");
        data.put("serverTime", timeService.now().toString());
        // 顶栏时间用它做基准：LocalDateTime 字符串会被截断到秒，毫秒级偏移才准
        data.put("epochMillis", timeService.now()
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        data.put("clockMode", timeService.modeName());
        return R.ok(data);
    }
}
