package com.ld.dms.app.infrastructure.audit;

import com.ld.dms.app.infrastructure.mapper.AuditLogMapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.audit.SecurityAuditSink;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/**
 * 将安全审计事件持久化到 cmn_audit_log：使用独立事务写入，失败不影响主业务；
 * 字段超长时按列宽截断，detail 已由调用方保证不含明文 PII/密码/Token。
 */
@Component
public class AuditLogSink implements SecurityAuditSink {

    private static final int MAX_CHANNEL = 16;
    private static final int MAX_ACTION = 64;
    private static final int MAX_TARGET_TYPE = 64;
    private static final int MAX_TARGET_ID = 128;
    private static final int MAX_RESULT = 16;
    private static final int MAX_CLIENT_IP = 64;
    private static final int MAX_DETAIL = 1024;
    private static final int MAX_TRACE_ID = 64;

    private final AuditLogMapper auditLogMapper;
    private final TransactionTemplate transactionTemplate;

    public AuditLogSink(AuditLogMapper auditLogMapper, PlatformTransactionManager transactionManager) {
        this.auditLogMapper = auditLogMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @PostConstruct
    void register() {
        SecurityAuditLogger.setSink(this);
    }

    @PreDestroy
    void unregister() {
        SecurityAuditLogger.clearSink();
    }

    @Override
    public void accept(SecurityAuditEvent event) {
        AuditLogEntity entity = toEntity(event);
        transactionTemplate.executeWithoutResult(status -> auditLogMapper.insert(entity));
    }

    private static AuditLogEntity toEntity(SecurityAuditEvent event) {
        LocalDateTime now = LocalDateTime.now();
        AuditLogEntity entity = new AuditLogEntity();
        entity.setTenantId(event.tenantId());
        entity.setChannel(truncate(defaultIfBlank(event.channel(), "unknown"), MAX_CHANNEL));
        entity.setOperatorId(event.operatorId());
        entity.setAction(truncate(defaultIfBlank(event.action(), "UNKNOWN"), MAX_ACTION));
        entity.setTargetType(truncate(defaultIfBlank(event.targetType(), "UNKNOWN"), MAX_TARGET_TYPE));
        entity.setTargetId(truncate(event.targetId(), MAX_TARGET_ID));
        entity.setResult(truncate(defaultIfBlank(event.result(), "UNKNOWN"), MAX_RESULT));
        entity.setClientIp(truncate(event.clientIp(), MAX_CLIENT_IP));
        entity.setDetail(truncate(event.detail(), MAX_DETAIL));
        entity.setTraceId(truncate(event.traceId(), MAX_TRACE_ID));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return entity;
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
