package com.ld.dms.tenant.infrastructure.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.domain.TenantEntity;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.infrastructure.mapper.TenantMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantCacheServiceTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private TenantMapper tenantMapper;
    private TenantSettingMapper tenantSettingMapper;
    private TenantCacheService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        tenantMapper = mock(TenantMapper.class);
        tenantSettingMapper = mock(TenantSettingMapper.class);
        service = new TenantCacheService(redisTemplate, new ObjectMapper(), tenantMapper, tenantSettingMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void getTenantReadsFromCacheWithoutQueryingDatabase() {
        when(valueOps.get("dms:iam:tenant:id:7"))
                .thenReturn("{\"id\":7,\"tenantCode\":\"T7\",\"tenantName\":\"Tenant 7\",\"status\":\"ACTIVE\"}");

        TenantSummary summary = service.getTenant(7L);

        assertThat(summary).isEqualTo(new TenantSummary(7L, "T7", "Tenant 7", TenantStatus.ACTIVE));
        verify(tenantMapper, never()).selectOne(any());
    }

    @Test
    void getTenantMissLoadsFromMapperAndCachesWithFiveMinuteTtl() {
        when(valueOps.get("dms:iam:tenant:id:7")).thenReturn(null);
        TenantEntity entity = new TenantEntity();
        entity.setId(7L);
        entity.setTenantCode("T7");
        entity.setTenantName("Tenant 7");
        entity.setStatus(TenantStatus.SUSPENDED);
        when(tenantMapper.selectOne(any())).thenReturn(entity);

        TenantSummary summary = service.getTenant(7L);

        assertThat(summary.status()).isEqualTo(TenantStatus.SUSPENDED);
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("dms:iam:tenant:id:7"), json.capture(), eq(Duration.ofMinutes(5)));
        assertThat(json.getValue()).contains("\"tenantCode\":\"T7\"");
    }

    @Test
    void getTenantReturnsNullWhenMissingOrIdInvalid() {
        when(valueOps.get(anyString())).thenReturn(null);
        when(tenantMapper.selectOne(any())).thenReturn(null);

        assertThat(service.getTenant(8L)).isNull();
        assertThat(service.getTenant(0L)).isNull();
        verify(valueOps, never()).set(eq("dms:iam:tenant:id:8"), anyString(), any(Duration.class));
    }

    @Test
    void findByCodeCachesByCodeKeyAndReturnsEmptyWhenMissing() {
        when(valueOps.get("dms:iam:tenant:code:T7")).thenReturn(null);
        TenantEntity entity = new TenantEntity();
        entity.setId(7L);
        entity.setTenantCode("T7");
        entity.setTenantName("Tenant 7");
        entity.setStatus(TenantStatus.ACTIVE);
        when(tenantMapper.selectOne(any())).thenReturn(entity);

        Optional<TenantSummary> found = service.findByCode("T7");

        assertThat(found).contains(new TenantSummary(7L, "T7", "Tenant 7", TenantStatus.ACTIVE));
        verify(valueOps).set(eq("dms:iam:tenant:code:T7"), anyString(), eq(Duration.ofMinutes(5)));
        assertThat(service.findByCode(" ")).isEmpty();
    }

    @Test
    void getTenantSettingRunsMapperInsideTenantContextAndCaches() {
        when(valueOps.get("dms:iam:tenant:setting:7")).thenReturn(null);
        Long[] observedTenant = new Long[1];
        when(tenantSettingMapper.selectOne(any())).thenAnswer(invocation -> {
            observedTenant[0] = TenantContext.getTenantId();
            TenantSettingEntity entity = new TenantSettingEntity();
            entity.setTenantId(7L);
            entity.setAutoApproveDistributor(true);
            entity.setSelfPurchaseCommission(false);
            entity.setSettlementWindowDays(10);
            entity.setMaxCommissionDepth(3);
            entity.setWithdrawMinAmount(100L);
            entity.setWithdrawFeeRateBps(50);
            entity.setWithdrawAutoApproveLimit(500L);
            return entity;
        });

        TenantSettingSnapshot snapshot = service.getTenantSetting(7L);

        assertThat(observedTenant[0]).isEqualTo(7L);
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(snapshot).isEqualTo(new TenantSettingSnapshot(7L, true, false, 10, 3, 100L, 50, 500L));
        verify(valueOps).set(eq("dms:iam:tenant:setting:7"), anyString(), eq(Duration.ofMinutes(5)));
    }

    @Test
    void corruptedCacheEntryIsDeletedAndReloaded() {
        when(valueOps.get("dms:iam:tenant:id:7")).thenReturn("{broken");
        when(tenantMapper.selectOne(any())).thenReturn(null);

        assertThat(service.getTenant(7L)).isNull();
        verify(redisTemplate).delete("dms:iam:tenant:id:7");
    }

    @Test
    void evictMethodsDeleteMatchingKeys() {
        service.evictTenant(7L, "T7");
        service.evictTenant(0L, null);
        service.evictTenantSetting(7L);
        service.evictTenantSetting(0L);

        verify(redisTemplate).delete("dms:iam:tenant:id:7");
        verify(redisTemplate).delete("dms:iam:tenant:code:T7");
        verify(redisTemplate).delete("dms:iam:tenant:setting:7");
    }
}
