package com.ld.dms.tenant.application;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 租户查询 Facade 实现：经短缓存读取租户状态与业务规则配置。
 */
@Service
public class TenantQueryFacadeImpl implements TenantQueryFacade {

    private static final String SETTING_NOT_FOUND_MESSAGE = "租户配置不存在";

    private final TenantCacheService tenantCacheService;

    public TenantQueryFacadeImpl(TenantCacheService tenantCacheService) {
        this.tenantCacheService = tenantCacheService;
    }

    @Override
    public boolean isTenantActive(long tenantId) {
        TenantSummary summary = tenantCacheService.getTenant(tenantId);
        return summary != null && summary.status() == TenantStatus.ACTIVE;
    }

    @Override
    public int settlementWindowDays(long tenantId) {
        return getTenantSetting(tenantId).settlementWindowDays();
    }

    @Override
    public Optional<TenantSummary> findByCode(String tenantCode) {
        return tenantCacheService.findByCode(tenantCode);
    }

    @Override
    public TenantSettingSnapshot getTenantSetting(long tenantId) {
        TenantSettingSnapshot snapshot = tenantCacheService.getTenantSetting(tenantId);
        if (snapshot == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, SETTING_NOT_FOUND_MESSAGE);
        }
        return snapshot;
    }
}
