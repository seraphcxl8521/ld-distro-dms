package com.ld.dms.assistant.store;

import com.ld.dms.common.tenant.TenantContext;

import java.util.function.Supplier;

/**
 * 助手存储公共校验与租户上下文绑定：字符串主键严格解析（Fail-Closed），平台租户（0）走 {@code runAsPlatform}。
 */
final class AssistantStoreSupport {

    private AssistantStoreSupport() {
    }

    static long tenantId(String value) {
        long parsed = parse("tenantId", value);
        if (parsed < TenantContext.PLATFORM_TENANT_ID) {
            throw new IllegalArgumentException("tenantId 不能为负数: " + value);
        }
        return parsed;
    }

    static long userId(String value) {
        long parsed = parse("userId", value);
        if (parsed <= 0) {
            throw new IllegalArgumentException("userId 必须大于 0: " + value);
        }
        return parsed;
    }

    static long positiveId(String name, Long value) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException(name + " 必须大于 0: " + value);
        }
        return value;
    }

    static <T> T withTenant(long tenantId, Supplier<T> action) {
        if (tenantId == TenantContext.PLATFORM_TENANT_ID) {
            return TenantContext.runAsPlatform(action);
        }
        return TenantContext.runInTenant(tenantId, action);
    }

    static void withTenant(long tenantId, Runnable action) {
        if (tenantId == TenantContext.PLATFORM_TENANT_ID) {
            TenantContext.runAsPlatform(action);
        } else {
            TenantContext.runInTenant(tenantId, action);
        }
    }

    private static long parse(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " 必须为数字: " + value, ex);
        }
    }
}
