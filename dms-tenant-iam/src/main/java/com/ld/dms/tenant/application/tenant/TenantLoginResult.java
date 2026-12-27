package com.ld.dms.tenant.application.tenant;

import java.util.List;

/**
 * 租户端登录结果：Token 与当前账号的角色、权限码列表。
 */
public record TenantLoginResult(String token,
                                long tenantId,
                                String tenantCode,
                                long userId,
                                String username,
                                List<String> roles,
                                List<String> permissions) {

    public TenantLoginResult {
        roles = roles == null ? List.of() : List.copyOf(roles);
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}
