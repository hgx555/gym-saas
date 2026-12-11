package com.gym.controller;

import com.gym.common.R;
import com.gym.service.StoreClosureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 门店营业状态（新增功能）：所有登录用户可读，用于页面顶部停业横幅。 */
@Tag(name = "26-门店状态")
@RestController
@RequestMapping("/api/store-status")
public class StoreStatusController {

    private final StoreClosureService closureService;

    public StoreStatusController(StoreClosureService closureService) {
        this.closureService = closureService;
    }

    @Operation(summary = "当前是否停业 + 当前/最近的公告")
    @GetMapping
    public R<Map<String, Object>> status() {
        return R.ok(closureService.status());
    }
}
