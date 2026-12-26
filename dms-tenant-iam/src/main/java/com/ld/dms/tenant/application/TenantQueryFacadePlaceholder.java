package com.ld.dms.tenant.application;

import com.ld.dms.tenant.api.TenantQueryFacade;

/**
 * 租户查询 Facade 编译占位实现，待租户模块业务落地后替换为真实实现。
 */
public class TenantQueryFacadePlaceholder implements TenantQueryFacade {

    @Override
    public boolean isTenantActive(long tenantId) {
        throw new UnsupportedOperationException("待租户模块业务实现");
    }

    @Override
    public int settlementWindowDays(long tenantId) {
        throw new UnsupportedOperationException("待租户模块业务实现");
    }
}
