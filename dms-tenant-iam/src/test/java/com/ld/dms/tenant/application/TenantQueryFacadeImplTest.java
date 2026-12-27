package com.ld.dms.tenant.application;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantQueryFacadeImplTest {

    private TenantCacheService cacheService;
    private TenantQueryFacadeImpl facade;

    @BeforeEach
    void setUp() {
        cacheService = mock(TenantCacheService.class);
        facade = new TenantQueryFacadeImpl(cacheService);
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
}
