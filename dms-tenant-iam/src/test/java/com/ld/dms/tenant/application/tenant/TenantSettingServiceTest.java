package com.ld.dms.tenant.application.tenant;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantSettingServiceTest {

    private static final long TENANT_ID = 31L;
    private static final long OPERATOR_ID = 100L;

    private TenantQueryFacade tenantQueryFacade;
    private TenantSettingMapper tenantSettingMapper;
    private TenantCacheService tenantCacheService;
    private TenantSettingService service;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        tenantSettingMapper = mock(TenantSettingMapper.class);
        tenantCacheService = mock(TenantCacheService.class);
        service = new TenantSettingService(tenantQueryFacade, tenantSettingMapper, tenantCacheService);
        auditAppender = new ListAppender<>();
        auditAppender.start();
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).addAppender(auditAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).detachAppender(auditAppender);
        TenantContext.clear();
    }

    @Test
    void getCurrentSettingDelegatesToFacadeForBoundTenant() {
        TenantSettingSnapshot snapshot = new TenantSettingSnapshot(TENANT_ID, true, false, 7, 2, 100L, 10, 500L);
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(snapshot);

        assertThat(service.getCurrentSetting()).isEqualTo(snapshot);
    }

    @Test
    void getCurrentSettingRequiresTenantContext() {
        TenantContext.clear();
        assertThatThrownBy(() -> service.getCurrentSetting()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void updateRejectsOutOfRangeValuesBeforeTouchingPersistence() {
        UpdateTenantSettingCommand bad = new UpdateTenantSettingCommand(true, true, 0, 2, 0L, 0, 0L);

        assertThatThrownBy(() -> service.updateCurrentSetting(bad, OPERATOR_ID, "ip"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(tenantSettingMapper, never()).selectCount(any());
        verify(tenantSettingMapper, never()).update(any(), any());
        verify(tenantCacheService, never()).evictTenantSetting(any(Long.class));
    }

    @Test
    void updateRejectsMissingSetting() {
        when(tenantSettingMapper.selectCount(any())).thenReturn(0L);
        UpdateTenantSettingCommand cmd = new UpdateTenantSettingCommand(true, false, 7, 2, 100L, 10, 500L);

        assertThatThrownBy(() -> service.updateCurrentSetting(cmd, OPERATOR_ID, "ip"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(tenantSettingMapper, never()).update(any(), any());
        verify(tenantCacheService, never()).evictTenantSetting(any(Long.class));
    }

    @Test
    void updatePersistsEvictsCacheAuditsAndReturnsNewSnapshot() {
        when(tenantSettingMapper.selectCount(any())).thenReturn(1L);
        UpdateTenantSettingCommand cmd = new UpdateTenantSettingCommand(true, true, 15, 3, 2000L, 250, 100000L);

        TenantSettingSnapshot snapshot = service.updateCurrentSetting(cmd, OPERATOR_ID, "10.0.0.9");

        ArgumentCaptor<TenantSettingEntity> captor = ArgumentCaptor.forClass(TenantSettingEntity.class);
        verify(tenantSettingMapper).update(captor.capture(), any());
        TenantSettingEntity updated = captor.getValue();
        assertThat(updated.getAutoApproveDistributor()).isTrue();
        assertThat(updated.getSelfPurchaseCommission()).isTrue();
        assertThat(updated.getSettlementWindowDays()).isEqualTo(15);
        assertThat(updated.getMaxCommissionDepth()).isEqualTo(3);
        assertThat(updated.getWithdrawMinAmount()).isEqualTo(2000L);
        assertThat(updated.getWithdrawFeeRateBps()).isEqualTo(250);
        assertThat(updated.getWithdrawAutoApproveLimit()).isEqualTo(100000L);
        verify(tenantCacheService).evictTenantSetting(TENANT_ID);
        assertThat(snapshot).isEqualTo(new TenantSettingSnapshot(TENANT_ID, true, true, 15, 3, 2000L, 250, 100000L));
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_SETTING_UPDATE\"")
                .contains("\"tenantId\":31")
                .contains("\"operatorId\":100")
                .contains("\"clientIp\":\"10.0.0.9\"");
    }
}
