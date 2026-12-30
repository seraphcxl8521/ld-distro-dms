package com.ld.dms.app.audit;

import java.time.LocalDateTime;

/**
 * 操作日志只读视图（detail 已由审计事件保证不含明文 PII/密码/Token）。
 */
public record AuditLogItemView(long id,
                               String channel,
                               Long operatorId,
                               String action,
                               String targetType,
                               String targetId,
                               String result,
                               String clientIp,
                               String detail,
                               String traceId,
                               LocalDateTime createdAt) {
}
