package com.gym.service;

import com.gym.common.TraceIdHolder;
import com.gym.entity.SysAuditLog;
import com.gym.entity.SysUser;
import com.gym.mapper.SysAuditLogMapper;
import com.gym.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 审计写入（UNIT-01，REQ-F-061）。
 *
 * 原则：审计失败绝不影响主流程（try/catch 吞掉并告警），
 * 否则会出现“业务成功但接口报错”的更糟结果。
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final SysAuditLogMapper auditMapper;
    private final SysUserMapper userMapper;

    public AuditService(SysAuditLogMapper auditMapper, SysUserMapper userMapper) {
        this.auditMapper = auditMapper;
        this.userMapper = userMapper;
    }

    public void record(Long actorId, String action, String objectType, Long objectId, String detail) {
        try {
            SysAuditLog entry = new SysAuditLog();
            entry.setActorId(actorId);
            if (actorId != null) {
                SysUser actor = userMapper.selectAnyById(actorId);
                if (actor != null) {
                    entry.setActorRole(actor.getRole());
                }
            }
            entry.setAction(action);
            entry.setObjectType(objectType);
            entry.setObjectId(objectId);
            entry.setAfterJson(detail);
            entry.setTraceId(TraceIdHolder.get());
            auditMapper.insert(entry);
        } catch (RuntimeException e) {
            log.warn("写审计失败 action={} object={}#{}：{}", action, objectType, objectId, e.getMessage());
        }
    }
}
