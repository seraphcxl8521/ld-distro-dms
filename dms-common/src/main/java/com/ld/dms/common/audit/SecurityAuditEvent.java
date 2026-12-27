package com.ld.dms.common.audit;

/**
 * 安全审计事件。detail 中严禁放入明文 PII、密码、Token 或密钥。
 * traceId / tenantId 为 null 时由 {@link SecurityAuditLogger} 从 MDC 与 {@code TenantContext} 补齐。
 */
public record SecurityAuditEvent(
        String traceId,
        String channel,
        Long tenantId,
        Long operatorId,
        String action,
        String targetType,
        String targetId,
        String result,
        String clientIp,
        String detail) {
}
