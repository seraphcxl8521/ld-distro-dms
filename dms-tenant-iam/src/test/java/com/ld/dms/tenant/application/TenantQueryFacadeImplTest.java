package com.ld.dms.tenant.application;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantQueryFacadeImplTest {

    private TenantCacheService cacheService;
    private UserMapper userMapper;
    private StpInterfaceImpl stpInterface;
    private TenantQueryFacadeImpl facade;

    @BeforeEach
    void setUp() {
        cacheService = mock(TenantCacheService.class);
        userMapper = mock(UserMapper.class);
        stpInterface = mock(StpInterfaceImpl.class);
        facade = new TenantQueryFacadeImpl(cacheService, userMapper, stpInterface);
    }

    @Test
    void isTenantActiveIsTrueOnlyForActiveTenant() {
        when(cacheService.getTenant(1L)).thenReturn(new TenantSummary(1L, "T1", "n", TenantStatus.ACTIVE));
        when(cacheService.getTenant(2L)).thenReturn(new TenantSummary(2L, "T2", "n", TenantStatus.SUSPENDED));
        when(cacheService.getTenant(3L)).thenReturn(null);

        assertThat(facade.isTenantActive(1L)).isTrue();
        assertThat(facade.isTenantActive(2L)).isFalse();
        assertThat(facade.isTenantActive(3L)).isFalse();
    }

    @Test
    void settlementWindowDaysAndSettingComeFromCache() {
        TenantSettingSnapshot snapshot = new TenantSettingSnapshot(1L, true, true, 12, 2, 0L, 0, 0L);
        when(cacheService.getTenantSetting(1L)).thenReturn(snapshot);

        assertThat(facade.getTenantSetting(1L)).isSameAs(snapshot);
        assertThat(facade.settlementWindowDays(1L)).isEqualTo(12);
    }

    @Test
    void missingSettingThrowsNotFoundBusinessException() {
        when(cacheService.getTenantSetting(9L)).thenReturn(null);

        assertThatThrownBy(() -> facade.getTenantSetting(9L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("租户配置不存在")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        assertThatThrownBy(() -> facade.settlementWindowDays(9L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("租户配置不存在");
    }

    @Test
    void findByCodeDelegatesToCache() {
        TenantSummary summary = new TenantSummary(1L, "T1", "n", TenantStatus.ACTIVE);
        when(cacheService.findByCode("T1")).thenReturn(Optional.of(summary));

        assertThat(facade.findByCode("T1")).contains(summary);
        assertThat(facade.findByCode("missing")).isEmpty();
    }

    @Test
    void findTenantSummaryMapsActiveFlagAndReturnsEmptyWhenMissing() {
        when(cacheService.getTenant(1L)).thenReturn(new TenantSummary(1L, "T1", "租户一", TenantStatus.ACTIVE));
        when(cacheService.getTenant(2L)).thenReturn(new TenantSummary(2L, "T2", "租户二", TenantStatus.SUSPENDED));
        when(cacheService.getTenant(3L)).thenReturn(null);

        assertThat(facade.findTenantSummary(1L))
                .contains(new TenantSummaryView(1L, "T1", "租户一", true));
        assertThat(facade.findTenantSummary(2L))
                .contains(new TenantSummaryView(2L, "T2", "租户二", false));
        assertThat(facade.findTenantSummary(3L)).isEmpty();
    }

    @Test
    void findTenantUserSecurityReturnsActiveSnapshotWithTokenVersionAndPermissions() {
        UserEntity user = user(7001L, UserStatus.ACTIVE);
        user.setTokenVersion(3);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(stpInterface.getPermissionList(7001L, IamStpKit.TYPE_TENANT))
                .thenReturn(List.of("order:read", "iam:user:read"));

        Optional<TenantUserSecuritySnapshot> snapshot = facade.findTenantUserSecurity(7L, 7001L);

        assertThat(snapshot).contains(new TenantUserSecuritySnapshot(7001L, "u7001", true, 3,
                Set.of("order:read", "iam:user:read")));
    }

    @Test
    void findTenantUserSecurityMarksDisabledAndDefaultsMissingTokenVersion() {
        UserEntity user = user(7002L, UserStatus.DISABLED);
        user.setTokenVersion(null);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(stpInterface.getPermissionList(7002L, IamStpKit.TYPE_TENANT)).thenReturn(List.of());

        Optional<TenantUserSecuritySnapshot> snapshot = facade.findTenantUserSecurity(7L, 7002L);

        assertThat(snapshot).contains(new TenantUserSecuritySnapshot(7002L, "u7002", false, 1, Set.of()));
    }

    @Test
    void findTenantUserSecurityReturnsEmptyForMissingUserOrInvalidIds() {
        when(userMapper.selectOne(any())).thenReturn(null);

        assertThat(facade.findTenantUserSecurity(7L, 7003L)).isEmpty();
        assertThat(facade.findTenantUserSecurity(0L, 7003L)).isEmpty();
        assertThat(facade.findTenantUserSecurity(7L, 0L)).isEmpty();
    }

    private static UserEntity user(long id, UserStatus status) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setTenantId(7L);
        user.setAccountType(AccountType.TENANT);
        user.setUsername("u" + id);
        user.setStatus(status);
        return user;
    }
}
