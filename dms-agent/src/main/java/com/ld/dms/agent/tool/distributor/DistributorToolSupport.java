package com.ld.dms.agent.tool.distributor;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.tenant.api.TenantPermission;

import java.util.Map;

/**
 * 分销商只读工具公共校验：RBAC 权限与授权业务域双重裁剪、租户提取与参数解析。
 */
final class DistributorToolSupport {

    static final String DOMAIN = DmsAgentDomains.DISTRIBUTOR;
    static final String PERMISSION = TenantPermission.DISTRIBUTOR_READ.code();

    private DistributorToolSupport() {
    }

    static boolean isAllowed(PrincipalContext principal) {
        return principal != null
                && principal.hasAuthority(PERMISSION)
                && principal.scopeValues(DmsAgentDomains.DIMENSION).contains(DOMAIN);
    }

    static long tenantId(AiToolContext context) {
        PrincipalContext principal = context == null ? null : context.principal();
        if (!isAllowed(principal)) {
            throw AiException.forbidden("Distributor domain is not authorized for the current principal");
        }
        long tenantId = parseLong(principal.tenantId());
        if (tenantId <= 0) {
            throw AiException.unauthorized("Missing tenant in agent principal");
        }
        return tenantId;
    }

    static long requirePositiveLong(Map<String, Object> arguments, String key) {
        Long value = optionalPositiveLong(arguments, key);
        if (value == null) {
            throw AiException.badRequest(key + " is required");
        }
        return value;
    }

    static Long optionalPositiveLong(Map<String, Object> arguments, String key) {
        Object raw = arguments == null ? null : arguments.get(key);
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            return null;
        }
        long parsed;
        if (raw instanceof Number number) {
            parsed = number.longValue();
        } else {
            try {
                parsed = Long.parseLong(String.valueOf(raw).trim());
            } catch (NumberFormatException ex) {
                throw AiException.badRequest(key + " must be numeric");
            }
        }
        if (parsed <= 0) {
            throw AiException.badRequest(key + " must be positive");
        }
        return parsed;
    }

    static Integer optionalNonNegativeInt(Map<String, Object> arguments, String key) {
        Object raw = arguments == null ? null : arguments.get(key);
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            return null;
        }
        int parsed;
        if (raw instanceof Number number) {
            parsed = number.intValue();
        } else {
            try {
                parsed = Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ex) {
                throw AiException.badRequest(key + " must be numeric");
            }
        }
        if (parsed < 0) {
            throw AiException.badRequest(key + " must not be negative");
        }
        return parsed;
    }

    static String optionalText(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    static long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return -1L;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }
}
