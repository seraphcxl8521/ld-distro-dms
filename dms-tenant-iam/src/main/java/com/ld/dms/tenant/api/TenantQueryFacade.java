package com.ld.dms.tenant.api;

/**
 * 租户查询对外 Facade：供其他模块同步只读查询租户基础信息与配置。
 */
public interface TenantQueryFacade {

    boolean isTenantActive(long tenantId);

    int settlementWindowDays(long tenantId);
}
