package com.ld.dms.tenant.application.platform;

import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;

/**
 * 平台端安全审计统一出口：channel 固定 platform、tenantId 固定 0，目标租户记入 targetId。
 * detail 严禁包含明文密码、Token 或明文 PII。
 */
final class PlatformAudit {

    private PlatformAudit() {
    }

    static void log(String action, Long operatorId, String targetType, String targetId,
                    String result, String clientIp, String detail) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null,
                IamStpKit.TYPE_PLATFORM,
                TenantContext.PLATFORM_TENANT_ID,
                operatorId,
                action,
                targetType,
                targetId,
                result,
                clientIp,
                detail));
    }
}
