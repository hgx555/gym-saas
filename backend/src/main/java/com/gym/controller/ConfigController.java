package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.ConfigUpdateRequest;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.AuditService;
import com.gym.service.SysConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 参数配置（UNIT-05 相邻，REQ-F-060）：仅店长，只改参数不改公式。
 *
 * 改完后：提成费率/系数会随下一次云端调用生效（后端读 sys_config 后作为入参传给函数），
 * 折扣与冻结规则同理；历史业务数据不受影响。
 */
@Tag(name = "20-参数配置")
@RestController
@RequestMapping("/api/admin/config")
@RequireRole({"MANAGER"})
public class ConfigController {

    private final SysConfigService configService;
    private final AuditService auditService;

    public ConfigController(SysConfigService configService, AuditService auditService) {
        this.configService = configService;
        this.auditService = auditService;
    }

    @Operation(summary = "读取全部参数")
    @GetMapping
    public R<Map<String, String>> all() {
        return R.ok(configService.all());
    }

    @Operation(summary = "修改单个参数")
    @PutMapping
    public R<Map<String, String>> update(@Valid @RequestBody ConfigUpdateRequest req,
                                         HttpServletRequest request) {
        String before = configService.all().get(req.getConfigKey());
        configService.update(req.getConfigKey(), req.getConfigValue(), req.getRemark());
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        auditService.record(operatorId, "CONFIG_UPDATE", "sys_config", null,
                "key=" + req.getConfigKey() + ",before=" + before + ",after=" + req.getConfigValue());
        return R.ok(Map.of(req.getConfigKey(), req.getConfigValue()));
    }
}
