package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 审计日志（表 sys_audit_log）：只增不改，记录关键写操作的前后值。 */
@Data
@TableName("sys_audit_log")
public class SysAuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long actorId;

    private String actorRole;

    private String action;

    private String objectType;

    private Long objectId;

    private String beforeJson;

    private String afterJson;

    private String traceId;

    private LocalDateTime createdAt;
}
