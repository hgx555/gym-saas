package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 经营看板（新增模块，非任务书要求）：店长一页看经营数据。 */
@Tag(name = "22-经营看板")
@RestController
@RequestMapping("/api/admin/dashboard")
@RequireRole({"MANAGER"})
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @Operation(summary = "经营看板：今日 KPI + 近 7 日趋势 + 本月教练产能")
    @GetMapping
    public R<Map<String, Object>> summary(@RequestParam(required = false) String date) {
        return R.ok(dashboardService.summary(date));
    }
}
