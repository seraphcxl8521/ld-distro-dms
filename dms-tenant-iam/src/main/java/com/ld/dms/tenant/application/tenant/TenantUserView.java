package com.ld.dms.tenant.application.tenant;

import com.ld.dms.tenant.domain.UserStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 租户账号列表视图：只暴露脱敏手机号，绝不包含明文手机号或密文。
 */
public record TenantUserView(long id,
                             String username,
                             String mobileMasked,
                             UserStatus status,
                             List<TenantRoleBriefView> roles,
                             LocalDateTime createdAt,
                             LocalDateTime updatedAt) {

    public TenantUserView {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
