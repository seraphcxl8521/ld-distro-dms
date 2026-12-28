package com.ld.dms.common.audit;

import com.ld.dms.common.export.ExportChannel;

/**
 * 导出审计事件。filterSummary 严禁包含明文 PII；traceId / tenantId 为 null 时由
 * {@link ExportAuditLogger} 从 MDC 与 {@code TenantContext} 补齐。
 */
public record ExportAuditEvent(
        String traceId,
        Long tenantId,
        ExportChannel channel,
        Long operatorId,
        String documentType,
        String filterSummary,
        long rowCount,
        long durationMs,
        ExportOutcome outcome) {
}
