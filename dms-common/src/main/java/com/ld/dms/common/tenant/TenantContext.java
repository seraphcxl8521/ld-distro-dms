package com.ld.dms.common.tenant;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 租户上下文：基于 ThreadLocal，请求结束或异步任务结束必须调用 {@link #clear()} 清理。
 * 跨租户的受控作用域统一走 {@code runInTenant} / {@code runAsPlatform} / {@code runIgnoreTenant}，
 * 退出时恢复进入前的租户与 ignore 标记，支持嵌套调用。
 */
public final class TenantContext {

    /** 平台超管作用域绑定的租户 ID；仅配合 {@link #isIgnoreTenant()} 白名单跨租户查询。 */
    public static final long PLATFORM_TENANT_ID = 0L;

    private static final ThreadLocal<Long> CURRENT_TENANT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IGNORE_TENANT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void setTenantId(long tenantId) {
        CURRENT_TENANT.set(tenantId);
    }

    public static Long getTenantId() {
        return CURRENT_TENANT.get();
    }

    public static long requireTenantId() {
        Long tenantId = CURRENT_TENANT.get();
        if (tenantId == null) {
            throw new IllegalStateException("TenantContext 未绑定租户 ID");
        }
        return tenantId;
    }

    public static boolean isIgnoreTenant() {
        return Boolean.TRUE.equals(IGNORE_TENANT.get());
    }

    public static <T> T runInTenant(long tenantId, Supplier<T> action) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId 必须大于 0: " + tenantId);
        }
        Objects.requireNonNull(action, "action");
        return runWith(tenantId, false, action);
    }

    public static void runInTenant(long tenantId, Runnable action) {
        Objects.requireNonNull(action, "action");
        runInTenant(tenantId, () -> {
            action.run();
            return null;
        });
    }

    public static <T> T runAsPlatform(Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        return runWith(PLATFORM_TENANT_ID, false, action);
    }

    public static void runAsPlatform(Runnable action) {
        Objects.requireNonNull(action, "action");
        runAsPlatform(() -> {
            action.run();
            return null;
        });
    }

    public static <T> T runIgnoreTenant(Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        Long previousTenant = CURRENT_TENANT.get();
        Boolean previousIgnore = IGNORE_TENANT.get();
        IGNORE_TENANT.set(Boolean.TRUE);
        try {
            return action.get();
        } finally {
            restore(CURRENT_TENANT, previousTenant);
            restore(IGNORE_TENANT, previousIgnore);
        }
    }

    public static void runIgnoreTenant(Runnable action) {
        Objects.requireNonNull(action, "action");
        runIgnoreTenant(() -> {
            action.run();
            return null;
        });
    }

    public static void clear() {
        CURRENT_TENANT.remove();
        IGNORE_TENANT.remove();
    }

    private static <T> T runWith(long tenantId, boolean ignoreTenant, Supplier<T> action) {
        Long previousTenant = CURRENT_TENANT.get();
        Boolean previousIgnore = IGNORE_TENANT.get();
        CURRENT_TENANT.set(tenantId);
        IGNORE_TENANT.set(ignoreTenant);
        try {
            return action.get();
        } finally {
            restore(CURRENT_TENANT, previousTenant);
            restore(IGNORE_TENANT, previousIgnore);
        }
    }

    private static <V> void restore(ThreadLocal<V> holder, V previous) {
        if (previous == null) {
            holder.remove();
        } else {
            holder.set(previous);
        }
    }
}
