package com.ld.dms.tenant.application.tenant;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 租户角色视图：展示角色编码、名称与已配置的权限码。
 */
public record TenantRoleView(long id,
                             String roleCode,
                             String roleName,
                             List<String> permissionCodes,
                             LocalDateTime createdAt,
                             LocalDateTime updatedAt) {

    public TenantRoleView {
        permissionCodes = permissionCodes == null ? List.of() : List.copyOf(permissionCodes);
    }
}
