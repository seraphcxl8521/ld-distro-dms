package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import com.ld.dms.distributor.domain.TierChangeType;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.domain.UpgradeRule;
import com.ld.dms.distributor.domain.UpgradeRuleCodec;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierChangeLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributorUpgradeServiceTest {

    private static final long TENANT_ID = 43L;

    private DistributorMapper distributorMapper;
    private TierMapper tierMapper;
    private TierChangeLogMapper tierChangeLogMapper;
    private EventConsumeIdempotencyPort idempotencyPort;
    private DistributorUpgradeService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DistributorEntity.class);
        TableInfoHelper.initTableInfo(assistant, TierEntity.class);
        TableInfoHelper.initTableInfo(assistant, TierChangeLogEntity.class);
    }

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        distributorMapper = mock(DistributorMapper.class);
        tierMapper = mock(TierMapper.class);
        tierChangeLogMapper = mock(TierChangeLogMapper.class);
        idempotencyPort = mock(EventConsumeIdempotencyPort.class);
        service = new DistributorUpgradeService(distributorMapper, tierMapper, tierChangeLogMapper, idempotencyPort);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void firstSettlementAccumulatesAndUpgradesToMatchedTier() {
        when(idempotencyPort.tryAcquire(TENANT_ID, "DST_UPGRADE", "ORDER_SETTLED:9001")).thenReturn(true);
        when(distributorMapper.selectOne(any()))
                .thenReturn(distributor(501L, null, 0, DistributorStatus.ACTIVE))
                .thenReturn(accumulated(501L, null, 0, DistributorStatus.ACTIVE, 12000L, 1));
        when(tierMapper.selectList(any())).thenReturn(List.of(tier(12L, 2, rule(
                UpgradeRule.MatchMode.ALL, 10000L, 1, null))));
        when(distributorMapper.update(isNull(), any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return 1;
        });

        service.onOrderSettled(TENANT_ID, 9001L, 501L, 12000L);

        verify(idempotencyPort).tryAcquire(TENANT_ID, "DST_UPGRADE", "ORDER_SETTLED:9001");
        List<LambdaUpdateWrapper<DistributorEntity>> updates = capturedUpdates(2);
        assertThat(updates.get(0).getSqlSet()).contains("settled_sales_amount").contains("settled_order_count");
        assertThat(updates.get(0).getParamNameValuePairs()).containsValues(12000L);
        assertThat(updates.get(1).getSqlSet()).contains("tier_id=").contains("tier_level=");
        assertThat(updates.get(1).getParamNameValuePairs()).containsValues(12L, 2);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<TierEntity, ?, ?>> tierCaptor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(tierMapper).selectList(tierCaptor.capture());
        assertThat(tierCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("tier_level >").contains("deleted_at IS NULL")
                .contains("ORDER BY tier_level DESC");

        ArgumentCaptor<TierChangeLogEntity> logCaptor = ArgumentCaptor.forClass(TierChangeLogEntity.class);
        verify(tierChangeLogMapper).insert(logCaptor.capture());
        TierChangeLogEntity log = logCaptor.getValue();
        assertThat(log.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(log.getDistributorId()).isEqualTo(501L);
        assertThat(log.getOldTierId()).isNull();
        assertThat(log.getNewTierId()).isEqualTo(12L);
        assertThat(log.getChangeType()).isEqualTo(TierChangeType.AUTO_UPGRADE);
        assertThat(log.getTriggerOrderId()).isEqualTo(9001L);
        assertThat(log.getReason()).isEqualTo("订单结算自动晋升");
        assertThat(log.getOperatorId()).isNull();
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void jumpsDirectlyToHighestMatchedTierWithSingleLog() {
        when(idempotencyPort.tryAcquire(any(Long.class), eq("DST_UPGRADE"), any(String.class))).thenReturn(true);
        when(distributorMapper.selectOne(any()))
                .thenReturn(distributor(501L, 10L, 1, DistributorStatus.ACTIVE))
                .thenReturn(accumulated(501L, 10L, 1, DistributorStatus.ACTIVE, 80000L, 1));
        when(tierMapper.selectList(any())).thenReturn(List.of(
                tier(15L, 5, rule(UpgradeRule.MatchMode.ALL, 100000L, 1, null)),
                tier(14L, 4, rule(UpgradeRule.MatchMode.ALL, 50000L, 1, null)),
                tier(13L, 3, rule(UpgradeRule.MatchMode.ALL, 10000L, 1, null))));

        service.onOrderSettled(TENANT_ID, 9002L, 501L, 80000L);

        verify(tierChangeLogMapper, times(1)).insert(any(TierChangeLogEntity.class));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper, times(2)).update(isNull(), captor.capture());
        LambdaUpdateWrapper<DistributorEntity> upgrade = (LambdaUpdateWrapper<DistributorEntity>) (Object) captor.getAllValues().get(1);
        assertThat(upgrade.getParamNameValuePairs().values()).contains(14L, 4).doesNotContain(15L, 5, 13L, 3);
    }

    @Test
    void duplicateOrderIsIdempotentAndSkipsEverything() {
        when(idempotencyPort.tryAcquire(TENANT_ID, "DST_UPGRADE", "ORDER_SETTLED:9001")).thenReturn(false);

        service.onOrderSettled(TENANT_ID, 9001L, 501L, 12000L);

        verify(distributorMapper, never()).selectOne(any());
        verify(distributorMapper, never()).update(any(), any());
        verify(tierMapper, never()).selectList(any());
        verify(tierChangeLogMapper, never()).insert(any(TierChangeLogEntity.class));
    }

    @Test
    void allRuleRequiresEveryThresholdWhileAnyRuleNeedsOne() {
        when(idempotencyPort.tryAcquire(any(Long.class), eq("DST_UPGRADE"), any(String.class))).thenReturn(true);
        when(distributorMapper.selectOne(any()))
                .thenReturn(distributor(501L, 10L, 1, DistributorStatus.ACTIVE))
                .thenReturn(accumulated(501L, 10L, 1, DistributorStatus.ACTIVE, 20000L, 1));

        // ALL: order count 1 < 5 so level 3 not matched.
        when(tierMapper.selectList(any())).thenReturn(List.of(tier(13L, 3, rule(
                UpgradeRule.MatchMode.ALL, 10000L, 5, null))));
        service.onOrderSettled(TENANT_ID, 9101L, 501L, 20000L);

        verify(distributorMapper, times(1)).update(isNull(), any());
        verify(tierChangeLogMapper, never()).insert(any(TierChangeLogEntity.class));

        // ANY: sales threshold reached even though order count not.
        when(distributorMapper.selectOne(any()))
                .thenReturn(distributor(501L, 10L, 1, DistributorStatus.ACTIVE))
                .thenReturn(accumulated(501L, 10L, 1, DistributorStatus.ACTIVE, 40000L, 2));
        when(tierMapper.selectList(any())).thenReturn(List.of(tier(14L, 4, rule(
                UpgradeRule.MatchMode.ANY, 10000L, 5, null))));
        service.onOrderSettled(TENANT_ID, 9102L, 501L, 20000L);

        verify(tierChangeLogMapper, times(1)).insert(any(TierChangeLogEntity.class));
    }

    @Test
    void frozenDistributorAccumulatesButNeverUpgrades() {
        when(idempotencyPort.tryAcquire(any(Long.class), eq("DST_UPGRADE"), any(String.class))).thenReturn(true);
        when(distributorMapper.selectOne(any())).thenReturn(distributor(502L, 10L, 1, DistributorStatus.FROZEN));

        service.onOrderSettled(TENANT_ID, 9201L, 502L, 20000L);

        verify(distributorMapper, times(1)).update(isNull(), any());
        verify(distributorMapper, times(1)).selectOne(any());
        verify(tierMapper, never()).selectList(any());
        verify(tierChangeLogMapper, never()).insert(any(TierChangeLogEntity.class));
    }

    @Test
    void missingOrTerminatedDistributorIsIgnoredAfterIdempotencyAcquired() {
        when(idempotencyPort.tryAcquire(any(Long.class), eq("DST_UPGRADE"), any(String.class))).thenReturn(true);
        when(distributorMapper.selectOne(any())).thenReturn(null);
        service.onOrderSettled(TENANT_ID, 9301L, 503L, 100L);

        when(distributorMapper.selectOne(any())).thenReturn(distributor(504L, 10L, 1, DistributorStatus.TERMINATED));
        service.onOrderSettled(TENANT_ID, 9302L, 504L, 100L);

        verify(distributorMapper, never()).update(any(), any());
        verify(tierMapper, never()).selectList(any());
        verify(idempotencyPort, times(2)).tryAcquire(eq(TENANT_ID), eq("DST_UPGRADE"), any(String.class));
    }

    @Test
    void negativeAmountIsRejectedBeforeIdempotency() {
        assertThatThrownBy(() -> service.onOrderSettled(TENANT_ID, 9001L, 501L, -1L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        verify(idempotencyPort, never()).tryAcquire(any(Long.class), any(String.class), any(String.class));
        verify(distributorMapper, never()).selectOne(any());
    }

    @Test
    void noTierMatchedKeepsDistributorTierUnchanged() {
        when(idempotencyPort.tryAcquire(any(Long.class), eq("DST_UPGRADE"), any(String.class))).thenReturn(true);
        when(distributorMapper.selectOne(any()))
                .thenReturn(distributor(501L, 10L, 1, DistributorStatus.ACTIVE))
                .thenReturn(accumulated(501L, 10L, 1, DistributorStatus.ACTIVE, 100L, 1));
        when(tierMapper.selectList(any())).thenReturn(List.of(tier(13L, 3, rule(
                UpgradeRule.MatchMode.ALL, 999999L, null, null))));

        service.onOrderSettled(TENANT_ID, 9401L, 501L, 100L);

        verify(distributorMapper, times(1)).update(isNull(), any());
        verify(tierChangeLogMapper, never()).insert(any(TierChangeLogEntity.class));
    }

    private List<LambdaUpdateWrapper<DistributorEntity>> capturedUpdates(int expectedCalls) {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper, times(expectedCalls)).update(isNull(), captor.capture());
        return captor.getAllValues().stream()
                .map(w -> (LambdaUpdateWrapper<DistributorEntity>) (Object) w)
                .toList();
    }

    private static DistributorEntity distributor(long id, Long tierId, int tierLevel, DistributorStatus status) {
        DistributorEntity entity = new DistributorEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setTierId(tierId);
        entity.setTierLevel(tierLevel);
        entity.setStatus(status);
        return entity;
    }

    private static DistributorEntity accumulated(long id, Long tierId, int tierLevel, DistributorStatus status,
                                                 long settledSalesAmount, int settledOrderCount) {
        DistributorEntity entity = distributor(id, tierId, tierLevel, status);
        entity.setSettledSalesAmount(settledSalesAmount);
        entity.setSettledOrderCount(settledOrderCount);
        return entity;
    }

    private static TierEntity tier(long id, int level, String ruleJson) {
        TierEntity tier = new TierEntity();
        tier.setId(id);
        tier.setTenantId(TENANT_ID);
        tier.setTierLevel(level);
        tier.setUpgradeRuleJson(ruleJson);
        return tier;
    }

    private static String rule(UpgradeRule.MatchMode mode, Long sales, Integer orders, Integer active) {
        return UpgradeRuleCodec.serialize(new UpgradeRule(mode, sales, orders, active));
    }
}
