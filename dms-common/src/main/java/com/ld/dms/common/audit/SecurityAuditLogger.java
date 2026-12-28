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

    private SecurityAuditLogger() {
    }

    public static void log(SecurityAuditEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event 不能为空");
        }
        write(format(event));
    }

    static void write(String line) {
        AUDIT.info(line);
    }

    static String format(SecurityAuditEvent event) {
        String traceId = firstNonBlank(event.traceId(), MDC.get(TraceConstants.MDC_TRACE_ID));
        Long tenantId = event.tenantId() != null ? event.tenantId() : TenantContext.getTenantId();
        return "{"
                + "\"traceId\":\"" + escape(traceId) + "\","
                + "\"channel\":\"" + escape(event.channel()) + "\","
                + "\"tenantId\":" + (tenantId == null ? "null" : tenantId) + ","
                + "\"operatorId\":" + (event.operatorId() == null ? "null" : event.operatorId()) + ","
                + "\"action\":\"" + escape(event.action()) + "\","
                + "\"targetType\":\"" + escape(event.targetType()) + "\","
                + "\"targetId\":\"" + escape(event.targetId()) + "\","
                + "\"result\":\"" + escape(event.result()) + "\","
                + "\"clientIp\":\"" + escape(event.clientIp()) + "\","
                + "\"detail\":\"" + escape(event.detail()) + "\""
                + "}";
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
