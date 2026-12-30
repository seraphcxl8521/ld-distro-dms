package com.ld.dms.tenant.api;

import java.util.Set;

/**
 * 租户运营账号实时安全快照：用于外部 Agent JWT 秒级熔断与实时 RBAC 权限裁剪。
 */
public record TenantUserSecuritySnapshot(long userId, String username, boolean active,
                                         int tokenVersion, Set<String> permissionCodes) {

    public TenantUserSecuritySnapshot {
        permissionCodes = permissionCodes == null ? Set.of() : Set.copyOf(permissionCodes);
    }
}
