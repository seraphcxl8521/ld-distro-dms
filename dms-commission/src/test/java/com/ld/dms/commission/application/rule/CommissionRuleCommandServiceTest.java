package com.ld.dms.commission.application.rule;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleOverrideEntity;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommissionRuleCommandServiceTest {

    private static final long TENANT_ID = 77L;

    private CommissionRuleMapper ruleMapper;
    private CommissionRuleOverrideMapper overrideMapper;
    private TenantQueryFacade tenantQueryFacade;
    private ActiveRuleCacheInvalidator cacheInvalidator;
    private ObjectProvider<ActiveRuleCacheInvalidator> invalidatorProvider;
    private CommissionRuleCommandService service;
    private TenantSettingSnapshot setting;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, CommissionRuleEntity.class);
        TableInfoHelper.initTableInfo(assistant, CommissionRuleOverrideEntity.class);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        ruleMapper = mock(CommissionRuleMapper.class);
        overrideMapper = mock(CommissionRuleOverrideMapper.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        cacheInvalidator = mock(ActiveRuleCacheInvalidator.class);
        invalidatorProvider = mock(ObjectProvider.class);
        when(invalidatorProvider.getIfAvailable()).thenReturn(cacheInvalidator);
        setting = new TenantSettingSnapshot(TENANT_ID, false, true, 7, 2, 100L, 0, 0L);
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting);
        service = new CommissionRuleCommandService(ruleMapper, overrideMapper, new RuleConfigCodec(),
                new CommissionProperties(), tenantQueryFacade, invalidatorProvider);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void createActiveDefaultRuleClearsOtherDefaultsAndEvicts() {
        doAnswer(invocation -> {
            invocation.<CommissionRuleEntity>getArgument(0).setId(100L);
            return 1;
        }).when(ruleMapper).insert(any(CommissionRuleEntity.class));

        CommissionRuleDetailView view = service.createRule(new CreateRuleCommand(
                " 默认规则 ", CommissionStrategyType.MULTI_LEVEL_RATE,
                payload(CalculationMode.RATE_BPS, Map.of(1, 500, 2, 200), Map.of()),
                RuleStatus.ACTIVE, true));

        ArgumentCaptor<CommissionRuleEntity> inserted = ArgumentCaptor.forClass(CommissionRuleEntity.class);
        verify(ruleMapper).insert(inserted.capture());
        CommissionRuleEntity entity = inserted.getValue();
        assertThat(entity.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(entity.getRuleName()).isEqualTo("默认规则");
        assertThat(entity.getVersion()).isEqualTo(1);
        assertThat(entity.getStatus()).isEqualTo(RuleStatus.ACTIVE);
        assertThat(entity.getIsDefault()).isTrue();
        assertThat(entity.getDeleteToken()).isZero();
        assertThat(entity.getRuleConfigJson()).contains("RATE_BPS").contains("\"1\":500").contains("\"2\":200");
        assertThat(view.rule().id()).isEqualTo(100L);
        assertThat(view.overrides()).isEmpty();

        ArgumentCaptor<LambdaUpdateWrapper<CommissionRuleEntity>> updateCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(ruleMapper).update(isNull(), updateCaptor.capture());
        assertThat(updateCaptor.getValue().getSqlSet()).contains("is_default");
        assertThat(updateCaptor.getValue().getParamNameValuePairs().values()).contains(false);
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void createRuleRejectsFixedAmountModeWith42217() {
        RuleConfigPayload fixed = new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.FIXED_AMOUNT, Map.of(), Map.of(), Map.of(1, 500L), Map.of());

        assertBusinessError(() -> service.createRule(new CreateRuleCommand(
                "固定金额主规则", CommissionStrategyType.MULTI_LEVEL_RATE, fixed, RuleStatus.INACTIVE, false)),
                ErrorCode.COMMISSION_RULE_INVALID);
        verify(ruleMapper, never()).insert(any(CommissionRuleEntity.class));
    }

    @Test
    void createRuleRejectsDepthOutOfRangeAndOverCapWith42217() {
        assertBusinessError(() -> service.createRule(new CreateRuleCommand(
                "深度越界", CommissionStrategyType.MULTI_LEVEL_RATE,
                payload(CalculationMode.RATE_BPS, Map.of(1, 500, 3, 100), Map.of()),
                RuleStatus.INACTIVE, false)), ErrorCode.COMMISSION_RULE_INVALID);

        assertBusinessError(() -> service.createRule(new CreateRuleCommand(
                "超封顶", CommissionStrategyType.MULTI_LEVEL_RATE,
                payload(CalculationMode.RATE_BPS, Map.of(1, 3000, 2, 2500), Map.of()),
                RuleStatus.INACTIVE, false)), ErrorCode.COMMISSION_RULE_INVALID);

        assertBusinessError(() -> service.createRule(new CreateRuleCommand(
                "超过千万分比", CommissionStrategyType.MULTI_LEVEL_RATE,
                payload(CalculationMode.RATE_BPS, Map.of(1, 11999), Map.of()),
                RuleStatus.INACTIVE, false)), ErrorCode.COMMISSION_RULE_INVALID);
        verify(ruleMapper, never()).insert(any(CommissionRuleEntity.class));
    }

    @Test
    void updateRuleIncrementsVersionInPlace() {
        CommissionRuleEntity existing = rule(10L, RuleStatus.INACTIVE, false, 3,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"RATE_BPS\","
                        + "\"levelRates\":{\"1\":500},\"tierDiffRates\":{}}");
        when(ruleMapper.selectOne(any())).thenReturn(existing);
        when(overrideMapper.selectList(any())).thenReturn(List.of());

        CommissionRuleDetailView view = service.updateRule(10L, new UpdateRuleCommand(
                "新名称", CommissionStrategyType.MULTI_LEVEL_RATE,
                payload(CalculationMode.RATE_BPS, Map.of(1, 600, 2, 100), Map.of())));

        ArgumentCaptor<LambdaUpdateWrapper<CommissionRuleEntity>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(ruleMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getSqlSet()).contains("version");
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(4);
        assertThat(view.rule().version()).isEqualTo(4);
        assertThat(view.rule().ruleName()).isEqualTo("新名称");
        assertThat(view.rule().ruleConfig().levelRates()).containsEntry(2, 100);
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void updateRuleEvictsOnlyAfterCommitWhenTransactionActive() {
        CommissionRuleEntity existing = rule(10L, RuleStatus.INACTIVE, false, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(existing);
        when(overrideMapper.selectList(any())).thenReturn(List.of());
        TransactionSynchronizationManager.initSynchronization();

        service.updateRule(10L, new UpdateRuleCommand("规则", CommissionStrategyType.MULTI_LEVEL_RATE,
                payload(CalculationMode.RATE_BPS, Map.of(1, 500), Map.of())));

        verify(cacheInvalidator, never()).evictAfterCommit(TENANT_ID);
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void activateRuleWithSetDefaultClearsOldDefaultAndMarksCurrent() {
        CommissionRuleEntity existing = rule(10L, RuleStatus.INACTIVE, false, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(existing);
        when(overrideMapper.selectList(any())).thenReturn(List.of());

        CommissionRuleDetailView view = service.activateRule(10L, true);

        ArgumentCaptor<LambdaUpdateWrapper<CommissionRuleEntity>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(ruleMapper, times(2)).update(isNull(), captor.capture());
        List<LambdaUpdateWrapper<CommissionRuleEntity>> wrappers = captor.getAllValues();
        assertThat(wrappers.get(0).getSqlSet()).contains("is_default");
        assertThat(wrappers.get(1).getSqlSet()).contains("status").contains("is_default");
        assertThat(wrappers.get(1).getParamNameValuePairs().values()).contains(RuleStatus.ACTIVE, true);
        assertThat(view.rule().status()).isEqualTo(RuleStatus.ACTIVE);
        assertThat(view.rule().isDefault()).isTrue();
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void activateRuleRevalidatesStoredConfigUnderCurrentTenantDepth() {
        CommissionRuleEntity existing = rule(10L, RuleStatus.INACTIVE, false, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500,\"2\":200,\"3\":300}}");
        when(ruleMapper.selectOne(any())).thenReturn(existing);

        assertBusinessError(() -> service.activateRule(10L, false), ErrorCode.COMMISSION_RULE_INVALID);
        verify(ruleMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(cacheInvalidator, never()).evictAfterCommit(TENANT_ID);
    }

    @Test
    void deactivateDefaultRuleClearsDefaultFlag() {
        CommissionRuleEntity existing = rule(10L, RuleStatus.ACTIVE, true, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(existing);
        when(overrideMapper.selectList(any())).thenReturn(List.of());

        CommissionRuleDetailView view = service.deactivateRule(10L);

        ArgumentCaptor<LambdaUpdateWrapper<CommissionRuleEntity>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(ruleMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getSqlSet()).contains("status").contains("is_default");
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(RuleStatus.INACTIVE, false);
        assertThat(view.rule().status()).isEqualTo(RuleStatus.INACTIVE);
        assertThat(view.rule().isDefault()).isFalse();
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void deleteActiveRuleIsForbidden() {
        CommissionRuleEntity existing = rule(10L, RuleStatus.ACTIVE, true, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(existing);

        assertBusinessError(() -> service.deleteRule(10L), ErrorCode.COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN);
        verify(ruleMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(overrideMapper, never()).selectList(any());
    }

    @Test
    void deleteInactiveRuleCascadesSoftDeleteOverrides() {
        CommissionRuleEntity existing = rule(10L, RuleStatus.INACTIVE, false, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(existing);
        CommissionRuleOverrideEntity o1 = override(21L, 10L, OverrideScopeType.SKU, "SKU-1", true, null);
        CommissionRuleOverrideEntity o2 = override(22L, 10L, OverrideScopeType.CATEGORY, "CAT-1", false, null);
        when(overrideMapper.selectList(any())).thenReturn(List.of(o1, o2));

        service.deleteRule(10L);

        ArgumentCaptor<LambdaUpdateWrapper<CommissionRuleEntity>> ruleCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(ruleMapper).update(isNull(), ruleCaptor.capture());
        assertThat(ruleCaptor.getValue().getSqlSet()).contains("deleted_at").contains("delete_token");
        assertThat(ruleCaptor.getValue().getParamNameValuePairs().values()).contains(10L);

        ArgumentCaptor<LambdaUpdateWrapper<CommissionRuleOverrideEntity>> overrideCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(overrideMapper, times(2)).update(isNull(), overrideCaptor.capture());
        List<Object> tokenValues = overrideCaptor.getAllValues().stream()
                .flatMap(w -> w.getParamNameValuePairs().values().stream()).toList();
        assertThat(tokenValues).contains(21L, 22L);
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void createOverrideRejectsDuplicateByCountAndByUniqueKey() {
        CommissionRuleEntity mainRule = rule(10L, RuleStatus.ACTIVE, true, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(mainRule);
        when(overrideMapper.selectCount(any())).thenReturn(1L);

        assertBusinessError(() -> service.createOverride(10L, new CreateOverrideCommand(
                OverrideScopeType.SKU, "SKU-1", false, null)), ErrorCode.COMMISSION_OVERRIDE_EXISTS);
        verify(overrideMapper, never()).insert(any(CommissionRuleOverrideEntity.class));

        when(overrideMapper.selectCount(any())).thenReturn(0L);
        when(overrideMapper.insert(any(CommissionRuleOverrideEntity.class))).thenThrow(new DuplicateKeyException("dup"));
        assertBusinessError(() -> service.createOverride(10L, new CreateOverrideCommand(
                OverrideScopeType.SKU, "SKU-1", false, null)), ErrorCode.COMMISSION_OVERRIDE_EXISTS);
    }

    @Test
    void createOverrideParticipateFalseAllowsNullConfig() {
        CommissionRuleEntity mainRule = rule(10L, RuleStatus.ACTIVE, true, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(mainRule);
        when(overrideMapper.selectCount(any())).thenReturn(0L);
        doAnswer(invocation -> {
            invocation.<CommissionRuleOverrideEntity>getArgument(0).setId(31L);
            return 1;
        }).when(overrideMapper).insert(any(CommissionRuleOverrideEntity.class));

        CommissionRuleOverrideView view = service.createOverride(10L, new CreateOverrideCommand(
                OverrideScopeType.SKU, " SKU-9 ", false, null));

        ArgumentCaptor<CommissionRuleOverrideEntity> captor = ArgumentCaptor.forClass(CommissionRuleOverrideEntity.class);
        verify(overrideMapper).insert(captor.capture());
        assertThat(captor.getValue().getExternalTargetId()).isEqualTo("SKU-9");
        assertThat(captor.getValue().getOverrideConfigJson()).isNull();
        assertThat(captor.getValue().getDeletedAt()).isNull();
        assertThat(view.id()).isEqualTo(31L);
        assertThat(view.participate()).isFalse();
        assertThat(view.overrideConfig()).isNull();
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void createOverrideParticipateTrueFixedAmountInheritsStrategyAndValidatesDepth() {
        CommissionRuleEntity mainRule = rule(10L, RuleStatus.ACTIVE, true, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(mainRule);
        when(overrideMapper.selectCount(any())).thenReturn(0L);
        doAnswer(invocation -> {
            invocation.<CommissionRuleOverrideEntity>getArgument(0).setId(32L);
            return 1;
        }).when(overrideMapper).insert(any(CommissionRuleOverrideEntity.class));

        RuleConfigPayload payload = new RuleConfigPayload(null, CalculationMode.FIXED_AMOUNT,
                Map.of(), Map.of(), Map.of(1, 500L, 2, 200L), Map.of());
        CommissionRuleOverrideView view = service.createOverride(10L, new CreateOverrideCommand(
                OverrideScopeType.SKU, "SKU-FIXED", true, payload));

        assertThat(view.overrideConfig().calculationMode()).isEqualTo(CalculationMode.FIXED_AMOUNT);
        assertThat(view.overrideConfig().strategyType()).isNull();
        assertThat(view.overrideConfig().levelFixedPerUnit()).containsEntry(1, 500L).containsEntry(2, 200L);

        RuleConfigPayload beyondDepth = new RuleConfigPayload(null, CalculationMode.FIXED_AMOUNT,
                Map.of(), Map.of(), Map.of(1, 500L, 3, 100L), Map.of());
        assertBusinessError(() -> service.createOverride(10L, new CreateOverrideCommand(
                OverrideScopeType.SKU, "SKU-DEEP", true, beyondDepth)), ErrorCode.COMMISSION_RULE_INVALID);
    }

    @Test
    void updateOverrideRejectsDuplicateExcludingSelfAndEvicts() {
        CommissionRuleEntity mainRule = rule(10L, RuleStatus.ACTIVE, true, 1,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        when(ruleMapper.selectOne(any())).thenReturn(mainRule);
        CommissionRuleOverrideEntity existing = override(31L, 10L, OverrideScopeType.SKU, "SKU-1", false, null);
        when(overrideMapper.selectOne(any())).thenReturn(existing);
        when(overrideMapper.selectCount(any())).thenReturn(1L);

        assertBusinessError(() -> service.updateOverride(10L, 31L, new UpdateOverrideCommand(
                OverrideScopeType.SKU, "SKU-2", false, null)), ErrorCode.COMMISSION_OVERRIDE_EXISTS);
        verify(overrideMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));

        when(overrideMapper.selectCount(any())).thenReturn(0L);
        CommissionRuleOverrideView view = service.updateOverride(10L, 31L, new UpdateOverrideCommand(
                OverrideScopeType.CATEGORY, "CAT-7", true,
                new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE, CalculationMode.RATE_BPS,
                        Map.of(1, 800), Map.of(), Map.of(), Map.of())));
        assertThat(view.scopeType()).isEqualTo(OverrideScopeType.CATEGORY);
        assertThat(view.participate()).isTrue();
        assertThat(view.overrideConfig().levelRates()).containsEntry(1, 800);
        verify(cacheInvalidator).evictAfterCommit(TENANT_ID);
    }

    @Test
    void listRulesReturnsPagedResult() {
        CommissionRuleEntity entity = rule(10L, RuleStatus.ACTIVE, true, 2,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}");
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<CommissionRuleEntity> page =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 10);
        page.setRecords(List.of(entity));
        page.setTotal(1L);
        when(ruleMapper.selectPage(any(), any())).thenReturn(page);

        PageResult<CommissionRuleView> result = service.listRules(RuleStatus.ACTIVE, 1, 10);

        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().get(0).id()).isEqualTo(10L);
        assertThat(result.items().get(0).version()).isEqualTo(2);
    }

    private static RuleConfigPayload payload(CalculationMode mode,
                                             Map<Integer, Integer> levelRates,
                                             Map<Integer, Integer> tierDiffRates) {
        return new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE, mode,
                levelRates, tierDiffRates, Map.of(), Map.of());
    }

    private static CommissionRuleEntity rule(long id, RuleStatus status, boolean isDefault, int version,
                                             CommissionStrategyType strategyType, String configJson) {
        CommissionRuleEntity entity = new CommissionRuleEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setRuleName("规则-" + id);
        entity.setVersion(version);
        entity.setStrategyType(strategyType);
        entity.setRuleConfigJson(configJson);
        entity.setIsDefault(isDefault);
        entity.setStatus(status);
        entity.setDeleteToken(0L);
        entity.setCreatedAt(LocalDateTime.of(2026, 12, 28, 10, 0));
        entity.setUpdatedAt(LocalDateTime.of(2026, 12, 28, 10, 0));
        return entity;
    }

    private static CommissionRuleOverrideEntity override(long id, long ruleId, OverrideScopeType scopeType,
                                                         String targetId, boolean participate, String configJson) {
        CommissionRuleOverrideEntity entity = new CommissionRuleOverrideEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setRuleId(ruleId);
        entity.setScopeType(scopeType);
        entity.setExternalTargetId(targetId);
        entity.setParticipate(participate);
        entity.setOverrideConfigJson(configJson);
        entity.setDeleteToken(0L);
        entity.setCreatedAt(LocalDateTime.of(2026, 12, 28, 10, 0));
        entity.setUpdatedAt(LocalDateTime.of(2026, 12, 28, 10, 0));
        return entity;
    }

    private static void assertBusinessError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
