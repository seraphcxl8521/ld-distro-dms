package com.ld.dms.tenant.api;

import java.util.Optional;

/**
 * 租户查询对外 Facade：供其他模块同步只读查询租户基础信息与配置。
 */
public interface TenantQueryFacade {

    boolean isTenantActive(long tenantId);

    int settlementWindowDays(long tenantId);

    Optional<TenantSummary> findByCode(String tenantCode);

    TenantSettingSnapshot getTenantSetting(long tenantId);

    TenantBrandingView getTenantBranding(long tenantId);

    Optional<TenantSummaryView> findTenantSummary(long tenantId);

    Optional<TenantUserSecuritySnapshot> findTenantUserSecurity(long tenantId, long userId);
}
