package com.gym.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.SysAuditLog;
import com.gym.mapper.SysAuditLogMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 审计日志查询（REQ-F-061，PAGE-12）：仅店长。 */
@Tag(name = "21-审计日志")
@RestController
@RequestMapping("/api/admin/audit-logs")
@RequireRole({"MANAGER"})
public class AuditController {

    private final SysAuditLogMapper auditMapper;

    public AuditController(SysAuditLogMapper auditMapper) {
        this.auditMapper = auditMapper;
    }

    @Operation(summary = "按动作或对象类型查审计日志")
    @GetMapping
    public R<List<SysAuditLog>> list(@RequestParam(required = false) String action,
                                     @RequestParam(required = false) String objectType) {
        QueryWrapper<SysAuditLog> qw = new QueryWrapper<>();
        if (action != null && !action.isBlank()) {
            qw.eq("action", action);
        }
        if (objectType != null && !objectType.isBlank()) {
            qw.eq("object_type", objectType);
        }
        qw.orderByDesc("id").last("limit 200");
        return R.ok(auditMapper.selectList(qw));
    }
}
