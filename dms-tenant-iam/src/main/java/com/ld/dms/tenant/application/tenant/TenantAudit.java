package com.ld.dms.tenant.application.tenant;

import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;

/**
 * 租户通道安全审计统一出口：channel 固定为 tenant，detail 中严禁放入明文 PII、密码或 Token。
 */
final class TenantAudit {

    static final String RESULT_SUCCESS = "SUCCESS";
    static final String RESULT_FAIL = "FAIL";

    private TenantAudit() {
    }

    static void log(Long tenantId, Long operatorId, String action, String targetType, String targetId,
                    String result, String clientIp, String detail) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, IamStpKit.TYPE_TENANT, tenantId, operatorId, action, targetType, targetId,
                result, clientIp, detail));
    }
}
