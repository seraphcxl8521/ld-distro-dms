package com.ld.dms.tenant.application.tenant;

import com.ld.dms.tenant.domain.UserStatus;

import java.util.List;

/**
 * 当前登录租户账号视图：仅返回脱敏手机号。
 */
public record TenantCurrentUserView(long tenantId,
                                    long userId,
                                    String username,
                                    String mobileMasked,
                                    UserStatus status,
                                    List<String> roles,
                                    List<String> permissions,
                                    String tenantName,
                                    String tenantLogoUrl,
                                    String tenantThemeColor) {

    public TenantCurrentUserView {
        roles = roles == null ? List.of() : List.copyOf(roles);
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}
