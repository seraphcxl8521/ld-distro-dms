package com.ld.dms.tenant.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantBrandingView;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.api.TenantSummaryView;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.tenant.infrastructure.security.StpInterfaceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.Set;

/**
 * 租户查询 Facade 实现：经短缓存读取租户状态与业务规则配置，
 * 并提供租户运营账号的实时安全快照（状态、token_version、RBAC 权限）。
 */
@Service
public class TenantQueryFacadeImpl implements TenantQueryFacade {

    private static final String SETTING_NOT_FOUND_MESSAGE = "租户配置不存在";
    private static final int DEFAULT_TOKEN_VERSION = 1;

    private final TenantCacheService tenantCacheService;
    private final UserMapper userMapper;
    private final StpInterfaceImpl stpInterface;

    @Autowired
    public TenantQueryFacadeImpl(TenantCacheService tenantCacheService,
                                 UserMapper userMapper,
                                 StpInterfaceImpl stpInterface) {
        this.tenantCacheService = tenantCacheService;
        this.userMapper = userMapper;
        this.stpInterface = stpInterface;
    }

    /** 仅依赖缓存查询的既有装配（dms-app 回归测试）保留此构造；安全快照查询需使用全参构造。 */
    public TenantQueryFacadeImpl(TenantCacheService tenantCacheService) {
        this(tenantCacheService, null, null);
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

    @Override
    public TenantBrandingView getTenantBranding(long tenantId) {
        TenantBrandingView branding = tenantCacheService.getBranding(tenantId);
        if (branding == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "租户不存在");
        }
        return branding;
    }

    @Override
    public Optional<TenantSummaryView> findTenantSummary(long tenantId) {
        TenantSummary summary = tenantCacheService.getTenant(tenantId);
        if (summary == null) {
            return Optional.empty();
        }
        return Optional.of(new TenantSummaryView(summary.id(), summary.tenantCode(), summary.tenantName(),
                summary.status() == TenantStatus.ACTIVE));
    }

    @Override
    public Optional<TenantUserSecuritySnapshot> findTenantUserSecurity(long tenantId, long userId) {
        if (tenantId <= 0 || userId <= 0) {
            return Optional.empty();
        }
        return TenantContext.runInTenant(tenantId, () -> {
            UserEntity user = userMapper.selectOne(new QueryWrapper<UserEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("id", userId)
                    .eq("account_type", AccountType.TENANT)
                    .isNull("deleted_at"));
            if (user == null) {
                return Optional.empty();
            }
            Set<String> permissionCodes = Set.copyOf(
                    stpInterface.getPermissionList(userId, IamStpKit.TYPE_TENANT));
            int tokenVersion = user.getTokenVersion() == null ? DEFAULT_TOKEN_VERSION : user.getTokenVersion();
            return Optional.of(new TenantUserSecuritySnapshot(userId, user.getUsername(),
                    user.getStatus() == UserStatus.ACTIVE, tokenVersion, permissionCodes));
        });
    }
}
