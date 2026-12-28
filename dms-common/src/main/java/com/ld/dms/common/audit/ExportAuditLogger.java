package com.ld.dms.common.audit;

import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.common.trace.TraceConstants;
import org.slf4j.MDC;

/**
 * 导出审计日志：与 {@link SecurityAuditLogger} 共用 {@value SecurityAuditLogger#LOGGER_NAME} 输出单行 JSON。
 */
public final class ExportAuditLogger {

    private ExportAuditLogger() {
    }

    public static void log(ExportAuditEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event 不能为空");
        }
        SecurityAuditLogger.write(format(event));
    }

    static String format(ExportAuditEvent event) {
        String traceId = event.traceId() != null && !event.traceId().isBlank()
                ? event.traceId()
                : MDC.get(TraceConstants.MDC_TRACE_ID);
        Long tenantId = event.tenantId() != null ? event.tenantId() : TenantContext.getTenantId();
        return "{"
                + "\"traceId\":\"" + SecurityAuditLogger.escape(traceId) + "\","
                + "\"tenantId\":" + (tenantId == null ? "null" : tenantId) + ","
                + "\"channel\":\"" + SecurityAuditLogger.escape(event.channel() == null ? null : event.channel().name()) + "\","
                + "\"operatorId\":" + (event.operatorId() == null ? "null" : event.operatorId()) + ","
                + "\"documentType\":\"" + SecurityAuditLogger.escape(event.documentType()) + "\","
                + "\"filterSummary\":\"" + SecurityAuditLogger.escape(event.filterSummary()) + "\","
                + "\"rowCount\":" + event.rowCount() + ","
                + "\"durationMs\":" + event.durationMs() + ","
                + "\"outcome\":\"" + SecurityAuditLogger.escape(event.outcome() == null ? null : event.outcome().name()) + "\""
                + "}";
    }
}
