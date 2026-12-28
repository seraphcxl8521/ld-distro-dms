package com.ld.dms.commission.application.rule;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.commission.domain.AttributionChainNode;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionLine;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleOverrideEntity;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommissionSimulateServiceTest {

    private static final long TENANT_ID = 88L;

    private CommissionRuleMapper ruleMapper;
    private CommissionRuleOverrideMapper overrideMapper;
    private TenantQueryFacade tenantQueryFacade;
    private CommissionSimulateService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, CommissionRuleEntity.class);
        TableInfoHelper.initTableInfo(assistant, CommissionRuleOverrideEntity.class);
    }

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        ruleMapper = mock(CommissionRuleMapper.class);
        overrideMapper = mock(CommissionRuleOverrideMapper.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        when(tenantQueryFacade.getTenantSetting(TENANT_ID))
                .thenReturn(new TenantSettingSnapshot(TENANT_ID, false, true, 7, 3, 100L, 0, 0L));
        service = new CommissionSimulateService(ruleMapper, overrideMapper, new RuleConfigCodec(),
                new CommissionProperties(), tenantQueryFacade);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void simulateHybridRuleInMemoryWithDepthLimitAndTierDiff() {
        when(ruleMapper.selectOne(any())).thenReturn(rule(1L, CommissionStrategyType.HYBRID,
                "{\"strategyType\":\"HYBRID\",\"calculationMode\":\"RATE_BPS\","
                        + "\"levelRates\":{\"1\":500,\"2\":200},"
                        + "\"tierDiffRates\":{\"1\":300,\"3\":800}}"));
        when(overrideMapper.selectList(any())).thenReturn(List.of());

        SimulateCommissionResult result = service.simulate(1L, new SimulateCommissionCommand(
                "SKU-1", "CAT-1", 1, 10000L, false,
                List.of(new AttributionChainNode(11L, 1),
                        new AttributionChainNode(12L, 1),
                        new AttributionChainNode(13L, 3))));

        assertThat(result.lines()).hasSize(4);
        assertThat(result.lines()).extracting(CommissionLine::beneficiaryDistributorId)
                .containsExactly(11L, 12L, 11L, 13L);
        assertThat(result.lines()).extracting(CommissionLine::commissionType)
                .containsExactly(CommissionType.DIRECT, CommissionType.INDIRECT,
                        CommissionType.TIER_DIFF, CommissionType.TIER_DIFF);
        assertThat(result.lines()).extracting(line -> line.commissionAmount().cents())
                .containsExactly(500L, 200L, 300L, 500L);
        assertThat(result.totalCommission().cents()).isEqualTo(1500L);
        verifyNoWrites();
    }

    @Test
    void simulateSkuOverrideTakesPrecedenceOverCategoryAndSupportsParticipateFalse() {
        when(ruleMapper.selectOne(any())).thenReturn(rule(1L, CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"RATE_BPS\","
                        + "\"levelRates\":{\"1\":500,\"2\":200}}"));
        when(overrideMapper.selectList(any())).thenReturn(List.of(
                override(21L, OverrideScopeType.CATEGORY, "CAT-1", true,
                        "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"RATE_BPS\","
                                + "\"levelRates\":{\"1\":900}}"),
                override(22L, OverrideScopeType.SKU, "SKU-1", true,
                        "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"RATE_BPS\","
                                + "\"levelRates\":{\"1\":1000,\"2\":500}}")));

        SimulateCommissionResult skuHit = service.simulate(1L, new SimulateCommissionCommand(
                "SKU-1", "CAT-1", 1, 10000L, false,
                List.of(new AttributionChainNode(11L, 1), new AttributionChainNode(12L, 2))));

        assertThat(skuHit.lines()).hasSize(2);
        assertThat(skuHit.lines().get(0).commissionAmount().cents()).isEqualTo(1000L);
        assertThat(skuHit.lines().get(1).commissionAmount().cents()).isEqualTo(500L);
        assertThat(skuHit.totalCommission().cents()).isEqualTo(1500L);

        SimulateCommissionResult categoryHit = service.simulate(1L, new SimulateCommissionCommand(
                "SKU-OTHER", "CAT-1", 1, 10000L, false,
                List.of(new AttributionChainNode(11L, 1))));
        assertThat(categoryHit.totalCommission().cents()).isEqualTo(900L);

        when(overrideMapper.selectList(any())).thenReturn(List.of(
                override(23L, OverrideScopeType.SKU, "SKU-OFF", false, null)));
        SimulateCommissionResult optedOut = service.simulate(1L, new SimulateCommissionCommand(
                "SKU-OFF", "CAT-1", 1, 10000L, false,
                List.of(new AttributionChainNode(11L, 1))));
        assertThat(optedOut.lines()).isEmpty();
        assertThat(optedOut.totalCommission().cents()).isZero();
        verifyNoWrites();
    }

    @Test
    void simulateFixedAmountOverrideTruncatesByCommissionableAmount() {
        when(ruleMapper.selectOne(any())).thenReturn(rule(1L, CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"RATE_BPS\","
                        + "\"levelRates\":{\"1\":500}}"));
        when(overrideMapper.selectList(any())).thenReturn(List.of(
                override(24L, OverrideScopeType.SKU, "SKU-FIXED", true,
                        "{\"strategyType\":\"HYBRID\",\"calculationMode\":\"FIXED_AMOUNT\","
                                + "\"levelFixedPerUnit\":{\"1\":600,\"2\":300},"
                                + "\"tierDiffFixedPerUnit\":{\"2\":100}}")));

        SimulateCommissionResult result = service.simulate(1L, new SimulateCommissionCommand(
                "SKU-FIXED", null, 1, 700L, false,
                List.of(new AttributionChainNode(11L, 1), new AttributionChainNode(12L, 2))));

        assertThat(result.lines()).hasSize(2);
        assertThat(result.lines()).allMatch(line -> line.calculationMode() == CalculationMode.FIXED_AMOUNT);
        assertThat(result.lines()).allMatch(line -> line.rateBps().value() == 0);
        assertThat(result.lines().get(0).beneficiaryDistributorId()).isEqualTo(11L);
        assertThat(result.lines().get(0).commissionType()).isEqualTo(CommissionType.DIRECT);
        assertThat(result.lines().get(0).commissionAmount().cents()).isEqualTo(600L);
        assertThat(result.lines().get(1).beneficiaryDistributorId()).isEqualTo(12L);
        assertThat(result.lines().get(1).commissionType()).isEqualTo(CommissionType.INDIRECT);
        assertThat(result.lines().get(1).commissionAmount().cents()).isEqualTo(100L);
        assertThat(result.totalCommission().cents()).isEqualTo(700L);
        verifyNoWrites();
    }

    @Test
    void simulateSelfPurchaseDisabledSkipsD0() {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID))
                .thenReturn(new TenantSettingSnapshot(TENANT_ID, false, false, 7, 2, 100L, 0, 0L));
        when(ruleMapper.selectOne(any())).thenReturn(rule(1L, CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"RATE_BPS\","
                        + "\"levelRates\":{\"1\":500,\"2\":200}}"));
        when(overrideMapper.selectList(any())).thenReturn(List.of());

        SimulateCommissionResult result = service.simulate(1L, new SimulateCommissionCommand(
                "SKU-1", "CAT-1", 1, 10000L, true,
                List.of(new AttributionChainNode(11L, 1), new AttributionChainNode(12L, 1))));

        assertThat(result.lines()).hasSize(1);
        assertThat(result.lines().get(0).beneficiaryDistributorId()).isEqualTo(12L);
        assertThat(result.lines().get(0).commissionType()).isEqualTo(CommissionType.DIRECT);
        assertThat(result.totalCommission().cents()).isEqualTo(500L);
        verifyNoWrites();
    }

    private void verifyNoWrites() {
        verify(ruleMapper, never()).insert(any(CommissionRuleEntity.class));
        verify(ruleMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(ruleMapper, never()).delete(any());
        verify(overrideMapper, never()).insert(any(CommissionRuleOverrideEntity.class));
        verify(overrideMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(overrideMapper, never()).delete(any());
    }

    private static CommissionRuleEntity rule(long id, CommissionStrategyType strategyType, String configJson) {
        CommissionRuleEntity entity = new CommissionRuleEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setRuleName("规则-" + id);
        entity.setVersion(1);
        entity.setStrategyType(strategyType);
        entity.setRuleConfigJson(configJson);
        entity.setIsDefault(true);
        entity.setStatus(RuleStatus.ACTIVE);
        entity.setDeleteToken(0L);
        return entity;
    }

    private static CommissionRuleOverrideEntity override(long id, OverrideScopeType scopeType, String targetId,
                                                         boolean participate, String configJson) {
        CommissionRuleOverrideEntity entity = new CommissionRuleOverrideEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setRuleId(1L);
        entity.setScopeType(scopeType);
        entity.setExternalTargetId(targetId);
        entity.setParticipate(participate);
        entity.setOverrideConfigJson(configJson);
        entity.setDeleteToken(0L);
        return entity;
    }
}
