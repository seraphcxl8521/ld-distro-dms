package com.ld.dms.agent.audit;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.AiAuditSink;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 将 kit 的 Agent 审计事件桥接到 cmn_audit_log（channel='agent'）：
 * 仅保留 clientId / grantId / latencyMs / 脱敏 args，严禁写入 PII、Token 或密钥。
 */
@Component
public class DmsAiAuditSink implements AiAuditSink {

    public static final String CHANNEL_AGENT = "agent";
    public static final String ACTION_GRANT_REVOKED = "AGENT_GRANT_REVOKED";
    private static final String TARGET_OAUTH_GRANT = "OAUTH_GRANT";
    private static final String TARGET_AGENT_TOOL = "AGENT_TOOL";
    private static final int MAX_DETAIL = 1024;

    private final PiiSanitizer piiSanitizer;

    public DmsAiAuditSink(PiiSanitizer piiSanitizer) {
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public void record(PrincipalContext principal, String action, String target, boolean success,
                       long latencyMs, Map<String, Object> metadata) {
        Map<String, Object> safeMetadata = metadata == null ? Map.of() : metadata;
        boolean grantAction = ACTION_GRANT_REVOKED.equals(action);
        String result = success ? "SUCCESS" : "FAIL";
        Long tenantId = parseLong(principal == null ? null : principal.tenantId());
        Long operatorId = parseLong(principal == null ? null : principal.userId());
        Long grantId = parseLongObject(safeMetadata.get("grantId"));
        String clientId = safeMetadata.get("clientId") == null
                ? null : String.valueOf(safeMetadata.get("clientId"));
        String detail = piiSanitizer.sanitizeText(buildDetail(clientId, grantId, latencyMs, result,
                safeMetadata.get("args")));
        String targetType = grantAction ? TARGET_OAUTH_GRANT
                : (target == null || target.isBlank() ? TARGET_AGENT_TOOL : target);
        String targetId = grantAction && grantId != null ? String.valueOf(grantId) : null;
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, CHANNEL_AGENT, tenantId, operatorId, action, targetType, targetId,
                result, null, truncate(detail, MAX_DETAIL)));
    }

    private String buildDetail(String clientId, Long grantId, long latencyMs, String result, Object args) {
        StringBuilder detail = new StringBuilder();
        detail.append("clientId=").append(clientId == null ? "" : clientId)
                .append(" grantId=").append(grantId == null ? "" : grantId)
                .append(" latencyMs=").append(latencyMs)
                .append(" result=").append(result);
        if (args != null) {
            detail.append(" args=").append(args);
        }
        return detail.toString();
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Long parseLongObject(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return parseLong(value == null ? null : String.valueOf(value));
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
