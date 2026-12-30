package com.ld.dms.commission.application.query;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.commission.application.rule.CommissionRuleCommandService;
import com.ld.dms.commission.application.rule.CommissionRuleOverrideView;
import com.ld.dms.commission.application.rule.CommissionRuleView;
import com.ld.dms.commission.application.rule.CommissionSimulateService;
import com.ld.dms.commission.application.rule.SimulateCommissionCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionResult;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.money.Money;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CommissionQueryFacadeImplTest {

    private static final long TENANT_ID = 7L;
    private static final long OTHER_TENANT_ID = 9L;
    private static final long ORDER_ITEM_ID = 2001L;
    private static final long DISTRIBUTOR_ID = 55L;
    private static final long RULE_ID = 31L;

    private CommissionRecordMapper commissionRecordMapper;
    private CommissionQueryService commissionQueryService;
    private CommissionRuleCommandService commissionRuleCommandService;
    private CommissionSimulateService commissionSimulateService;
    private CommissionQueryFacadeImpl facade;

    @BeforeEach
    void setUp() {
        commissionRecordMapper = mock(CommissionRecordMapper.class);
        commissionQueryService = mock(CommissionQueryService.class);
        commissionRuleCommandService = mock(CommissionRuleCommandService.class);
        commissionSimulateService = mock(CommissionSimulateService.class);
        facade = new CommissionQueryFacadeImpl(commissionRecordMapper, commissionQueryService,
                commissionRuleCommandService, commissionSimulateService);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void statusOfQueriesUniqueKeyInTenantScopeAndRestoresContext() {
        CommissionRecordEntity entity = record(CommissionStatus.PENDING);
        when(commissionRecordMapper.selectOne(any(Wrapper.class))).thenReturn(entity);
        TenantContext.setTenantId(OTHER_TENANT_ID);

        CommissionStatus status = facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "DIRECT");

        assertThat(status).isEqualTo(CommissionStatus.PENDING);
        assertThat(TenantContext.getTenantId()).isEqualTo(OTHER_TENANT_ID);

        ArgumentCaptor<Wrapper<CommissionRecordEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper).selectOne(wrapperCaptor.capture());
        QueryWrapper<CommissionRecordEntity> wrapper =
                (QueryWrapper<CommissionRecordEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("order_item_id")
                .contains("beneficiary_distributor_id").contains("commission_type");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "DIRECT")
                .doesNotContain(OTHER_TENANT_ID);
    }

    @Test
    void statusOfReturnsNullWhenMissingOrTypeBlank() {
        when(commissionRecordMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThat(facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "INDIRECT")).isNull();
        assertThat(facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, null)).isNull();
        assertThat(facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "  ")).isNull();
    }

    @Test
    void statusOfRejectsNonPositiveTenantId() {
        assertThatThrownBy(() -> facade.statusOf(0L, ORDER_ITEM_ID, DISTRIBUTOR_ID, "DIRECT"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(commissionRecordMapper);
    }

    @Test
    void listRulesDelegatesWithTenantScopeAndPageLimit() {
        CommissionRuleView rule = new CommissionRuleView(RULE_ID, "默认多级规则", 1,
                CommissionStrategyType.MULTI_LEVEL_RATE, null, true, RuleStatus.ACTIVE, null, null);
        AtomicLong capturedTenant = new AtomicLong();
        doAnswer(invocation -> {
            capturedTenant.set(TenantContext.getTenantId());
            return new PageResult<>(List.of(rule), 1L, 1, 50);
        }).when(commissionRuleCommandService).listRules(eq(RuleStatus.ACTIVE), eq(1), eq(50));
        TenantContext.setTenantId(OTHER_TENANT_ID);

        PageResult<CommissionRuleView> page = facade.listRules(TENANT_ID, RuleStatus.ACTIVE, 1, 50);

        assertThat(page.items()).containsExactly(rule);
        assertThat(capturedTenant.get()).isEqualTo(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isEqualTo(OTHER_TENANT_ID);
    }

    @Test
    void listRulesRejectsOversizedOrInvalidPage() {
        assertThatThrownBy(() -> facade.listRules(TENANT_ID, null, 1, 51))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.listRules(TENANT_ID, null, 0, 20))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.listRules(0L, null, 1, 20))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(commissionRuleCommandService);
    }

    @Test
    void listRuleOverridesDelegatesInTenantScope() {
        CommissionRuleOverrideView override = new CommissionRuleOverrideView(71L, RULE_ID, null,
                "SKU-1", true, null, null, null);
        when(commissionRuleCommandService.listOverrides(RULE_ID)).thenReturn(List.of(override));

        List<CommissionRuleOverrideView> overrides = facade.listRuleOverrides(TENANT_ID, RULE_ID);

        assertThat(overrides).containsExactly(override);
        verify(commissionRuleCommandService).listOverrides(RULE_ID);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void simulateDelegatesInTenantScopeWithoutMapperWrites() {
        SimulateCommissionCommand command = new SimulateCommissionCommand(
                "SKU-1", "CAT-1", 1, 10000L, false, List.of());
        SimulateCommissionResult result = new SimulateCommissionResult(List.of(), Money.ofCents(500L));
        AtomicLong capturedTenant = new AtomicLong();
        when(commissionSimulateService.simulate(eq(RULE_ID), eq(command))).thenAnswer(invocation -> {
            capturedTenant.set(TenantContext.getTenantId());
            return result;
        });

        SimulateCommissionResult simulated = facade.simulate(TENANT_ID, RULE_ID, command);

        assertThat(simulated).isSameAs(result);
        assertThat(capturedTenant.get()).isEqualTo(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isNull();
        verifyNoInteractions(commissionRecordMapper);
    }

    @Test
    void pageRecordsNormalizesPageAndDelegatesInTenantScope() {
        CommissionRecordView view = new CommissionRecordView(501L, 10L, 11L, DISTRIBUTOR_ID, null,
                1, 1000L, 500, 500L, 0L, CommissionStatus.PENDING, null, null,
                LocalDateTime.of(2026, 12, 28, 10, 0), null);
        when(commissionQueryService.pageRecords(any())).thenReturn(new PageResult<>(List.of(view), 1L, 2, 50));
        CommissionRecordQuery query = new CommissionRecordQuery(10L, DISTRIBUTOR_ID,
                CommissionStatus.PENDING, null, null, null, null, 2, 50, "createdAt", "desc");

        PageResult<CommissionRecordView> page = facade.pageRecords(TENANT_ID, query);

        assertThat(page.items()).containsExactly(view);
        ArgumentCaptor<CommissionRecordQuery> captor = ArgumentCaptor.forClass(CommissionRecordQuery.class);
        verify(commissionQueryService).pageRecords(captor.capture());
        assertThat(captor.getValue()).isEqualTo(query);
        assertThat(captor.getValue().pageNo()).isEqualTo(2);
        assertThat(captor.getValue().pageSize()).isEqualTo(50);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void pageRecordsAndReversalsRejectPageSizeAboveFifty() {
        assertThatThrownBy(() -> facade.pageRecords(TENANT_ID, new CommissionRecordQuery(
                null, null, null, null, null, null, null, 1, 51, null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.pageReversals(TENANT_ID, new CommissionReversalQuery(
                null, null, null, null, null, null, null, 1, 51, null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.pageReversals(TENANT_ID, new CommissionReversalQuery(
                null, null, null, null, null, null, null, 0, 20, null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(commissionQueryService);
    }

    @Test
    void pageReversalsDelegatesWithNullQueryDefaults() {
        CommissionReversalView view = new CommissionReversalView(601L, 20L, 10L, 11L, 501L, DISTRIBUTOR_ID,
                500L, null, LocalDateTime.of(2026, 12, 28, 10, 0), null);
        when(commissionQueryService.pageReversals(any())).thenReturn(new PageResult<>(List.of(view), 1L, 1, 20));

        PageResult<CommissionReversalView> page = facade.pageReversals(TENANT_ID, null);

        assertThat(page.items()).containsExactly(view);
        ArgumentCaptor<CommissionReversalQuery> captor = ArgumentCaptor.forClass(CommissionReversalQuery.class);
        verify(commissionQueryService).pageReversals(captor.capture());
        assertThat(captor.getValue().pageNo()).isEqualTo(1);
        assertThat(captor.getValue().pageSize()).isEqualTo(20);
    }

    private static CommissionRecordEntity record(CommissionStatus status) {
        CommissionRecordEntity entity = new CommissionRecordEntity();
        entity.setId(501L);
        entity.setTenantId(TENANT_ID);
        entity.setOrderItemId(ORDER_ITEM_ID);
        entity.setBeneficiaryDistributorId(DISTRIBUTOR_ID);
        entity.setStatus(status);
        return entity;
    }
}
