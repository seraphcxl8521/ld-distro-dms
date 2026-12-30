package com.ld.dms.common.audit;

import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.common.trace.TraceConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * 安全审计日志输出：使用独立 SLF4J Logger 名称 {@value #LOGGER_NAME}，输出单行 JSON 便于采集。
 */
public final class SecurityAuditLogger {

    public static final String LOGGER_NAME = "SECURITY_AUDIT";

    private static final Logger AUDIT = LoggerFactory.getLogger(LOGGER_NAME);
    private static final Logger LOG = LoggerFactory.getLogger(SecurityAuditLogger.class);
    private static volatile SecurityAuditSink sink;

    private SecurityAuditLogger() {
    }

    public static void setSink(SecurityAuditSink auditSink) {
        sink = auditSink;
    }

    public static void clearSink() {
        sink = null;
    }

    public static void log(SecurityAuditEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event 不能为空");
        }
        SecurityAuditEvent resolved = resolve(event);
        write(format(resolved));
        emitToSink(resolved);
    }

    /**
     * 仅写入持久化 sink（用于已自行输出日志格式的审计事件，如导出审计）。
     */
    public static void record(SecurityAuditEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event 不能为空");
        }
        emitToSink(resolve(event));
    }

    static void write(String line) {
        AUDIT.info(line);
    }

    static String format(SecurityAuditEvent event) {
        SecurityAuditEvent resolved = resolve(event);
        return "{"
                + "\"traceId\":\"" + escape(resolved.traceId()) + "\","
                + "\"channel\":\"" + escape(resolved.channel()) + "\","
                + "\"tenantId\":" + (resolved.tenantId() == null ? "null" : resolved.tenantId()) + ","
                + "\"operatorId\":" + (resolved.operatorId() == null ? "null" : resolved.operatorId()) + ","
                + "\"action\":\"" + escape(resolved.action()) + "\","
                + "\"targetType\":\"" + escape(resolved.targetType()) + "\","
                + "\"targetId\":\"" + escape(resolved.targetId()) + "\","
                + "\"result\":\"" + escape(resolved.result()) + "\","
                + "\"clientIp\":\"" + escape(resolved.clientIp()) + "\","
                + "\"detail\":\"" + escape(resolved.detail()) + "\""
                + "}";
    }

    private static SecurityAuditEvent resolve(SecurityAuditEvent event) {
        String traceId = firstNonBlank(event.traceId(), MDC.get(TraceConstants.MDC_TRACE_ID));
        Long tenantId = event.tenantId() != null ? event.tenantId() : TenantContext.getTenantId();
        return new SecurityAuditEvent(traceId, event.channel(), tenantId, event.operatorId(),
                event.action(), event.targetType(), event.targetId(), event.result(), event.clientIp(),
                event.detail());
    }

    private static void emitToSink(SecurityAuditEvent event) {
        SecurityAuditSink current = sink;
        if (current == null) {
            return;
        }
        try {
            current.accept(event);
        } catch (RuntimeException e) {
            LOG.warn("安全审计事件落库失败 action={} errorType={}", event.action(), e.getClass().getSimpleName());
        }
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    static String escape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
