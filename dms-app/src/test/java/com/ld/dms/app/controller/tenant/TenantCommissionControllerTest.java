package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordDetailView;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.application.rule.CommissionRuleCommandService;
import com.ld.dms.commission.application.rule.CommissionRuleDetailView;
import com.ld.dms.commission.application.rule.CommissionRuleOverrideView;
import com.ld.dms.commission.application.rule.CommissionRuleView;
import com.ld.dms.commission.application.rule.CommissionSimulateService;
import com.ld.dms.commission.application.rule.CreateOverrideCommand;
import com.ld.dms.commission.application.rule.CreateRuleCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionResult;
import com.ld.dms.commission.application.rule.UpdateOverrideCommand;
import com.ld.dms.commission.application.rule.UpdateRuleCommand;
import com.ld.dms.commission.domain.AttributionChainNode;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionLine;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.money.Money;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantCommissionControllerTest {

    private static final long TENANT_ID = 10L;
    private static final long RULE_ID = 11L;
    private static final long OVERRIDE_ID = 21L;
    private static final long RECORD_ID = 31L;
    private static final long OPERATOR_ID = 10002L;

    private CommissionRuleCommandService commandService;
    private CommissionSimulateService simulateService;
    private CommissionQueryService queryService;
    private CsvExportExecutor exportExecutor;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        commandService = mock(CommissionRuleCommandService.class);
        simulateService = mock(CommissionSimulateService.class);
        queryService = mock(CommissionQueryService.class);
        exportExecutor = mock(CsvExportExecutor.class);
        mockMvc = TenantControllerTestSupport.mockMvc(
                new TenantCommissionController(commandService, simulateService, queryService, exportExecutor));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void listRulesMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRuleView view = ruleView(RuleStatus.ACTIVE, true, now);
        when(commandService.listRules(RuleStatus.ACTIVE, 2, 10))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/commission/rules")
                        .param("status", "ACTIVE")
                        .param("pageNo", "2")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(TenantControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(RULE_ID))
                .andExpect(jsonPath("$.data.items[0].strategyType").value("HYBRID"))
                .andExpect(jsonPath("$.data.items[0].ruleConfig.levelRates.1").value(500))
                .andExpect(jsonPath("$.data.items[0].status").value("ACTIVE")));
        verify(commandService).listRules(RuleStatus.ACTIVE, 2, 10);
    }

    @Test
    void getRuleDetailReturnsDetailView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRuleDetailView detail = new CommissionRuleDetailView(
                ruleView(RuleStatus.ACTIVE, true, now),
                List.of(overrideView(OVERRIDE_ID, OverrideScopeType.SKU, "SKU-1", true, now)));
        when(commandService.getRuleDetail(RULE_ID)).thenReturn(detail);

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/commission/rules/11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rule.id").value(RULE_ID))
                .andExpect(jsonPath("$.data.overrides[0].id").value(OVERRIDE_ID))
                .andExpect(jsonPath("$.data.overrides[0].externalTargetId").value("SKU-1")));
        verify(commandService).getRuleDetail(RULE_ID);
    }

    @Test
    void createRuleMapsCommand() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRuleDetailView detail = new CommissionRuleDetailView(
                ruleView(RuleStatus.INACTIVE, false, now), List.of());
        when(commandService.createRule(any())).thenReturn(detail);

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ruleName\":\"默认规则\",\"strategyType\":\"HYBRID\","
                                + "\"ruleConfig\":{\"calculationMode\":\"RATE_BPS\","
                                + "\"levelRates\":{\"1\":500,\"2\":200},"
                                + "\"tierDiffRates\":{\"1\":300}},"
                                + "\"status\":\"INACTIVE\",\"isDefault\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.rule.id").value(RULE_ID)));

        ArgumentCaptor<CreateRuleCommand> captor = ArgumentCaptor.forClass(CreateRuleCommand.class);
        verify(commandService).createRule(captor.capture());
        RuleConfigPayload expectedConfig = new RuleConfigPayload(null,
                CalculationMode.RATE_BPS, Map.of(1, 500, 2, 200), Map.of(1, 300), Map.of(), Map.of());
        assertThat(captor.getValue()).isEqualTo(new CreateRuleCommand("默认规则",
                CommissionStrategyType.HYBRID, expectedConfig, RuleStatus.INACTIVE, false));
    }

    @Test
    void updateRuleMapsCommand() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRuleDetailView detail = new CommissionRuleDetailView(
                ruleView(RuleStatus.ACTIVE, true, now), List.of());
        when(commandService.updateRule(eq(RULE_ID), any())).thenReturn(detail);

        withTenantLogin(() -> mockMvc.perform(put("/api/tenant/v1/commission/rules/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ruleName\":\"新名称\",\"strategyType\":\"MULTI_LEVEL_RATE\","
                                + "\"ruleConfig\":{\"calculationMode\":\"RATE_BPS\","
                                + "\"levelRates\":{\"1\":400}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rule.ruleName").value("默认规则")));

        ArgumentCaptor<UpdateRuleCommand> captor = ArgumentCaptor.forClass(UpdateRuleCommand.class);
        verify(commandService).updateRule(eq(RULE_ID), captor.capture());
        assertThat(captor.getValue()).isEqualTo(new UpdateRuleCommand("新名称",
                CommissionStrategyType.MULTI_LEVEL_RATE,
                new RuleConfigPayload(null, CalculationMode.RATE_BPS,
                        Map.of(1, 400), Map.of(), Map.of(), Map.of())));
    }

    @Test
    void activateRuleDefaultsSetDefaultTrueWhenBodyAbsent() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(commandService.activateRule(RULE_ID, true))
                .thenReturn(new CommissionRuleDetailView(ruleView(RuleStatus.ACTIVE, true, now), List.of()));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/activate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rule.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.rule.isDefault").value(true)));
        verify(commandService).activateRule(RULE_ID, true);
    }

    @Test
    void activateRuleHonorsExplicitSetDefault() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(commandService.activateRule(RULE_ID, false))
                .thenReturn(new CommissionRuleDetailView(ruleView(RuleStatus.ACTIVE, false, now), List.of()));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setDefault\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rule.isDefault").value(false)));
        verify(commandService).activateRule(RULE_ID, false);
    }

    @Test
    void activateRuleWithEmptyObjectDefaultsSetDefaultTrue() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(commandService.activateRule(RULE_ID, true))
                .thenReturn(new CommissionRuleDetailView(ruleView(RuleStatus.ACTIVE, true, now), List.of()));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk()));
        verify(commandService).activateRule(RULE_ID, true);
    }

    @Test
    void deactivateRuleDelegates() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(commandService.deactivateRule(RULE_ID))
                .thenReturn(new CommissionRuleDetailView(ruleView(RuleStatus.INACTIVE, false, now), List.of()));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/deactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rule.status").value("INACTIVE"))
                .andExpect(jsonPath("$.data.rule.isDefault").value(false)));
        verify(commandService).deactivateRule(RULE_ID);
    }

    @Test
    void deleteRuleDelegates() throws Exception {
        withTenantLogin(() -> mockMvc.perform(delete("/api/tenant/v1/commission/rules/11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0)));
        verify(commandService).deleteRule(RULE_ID);
    }

    @Test
    void deleteActiveRuleReturns422() throws Exception {
        org.mockito.Mockito.doThrow(new BusinessException(
                        ErrorCode.COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN))
                .when(commandService).deleteRule(RULE_ID);

        withTenantLogin(() -> mockMvc.perform(delete("/api/tenant/v1/commission/rules/11"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42218)));
        verify(commandService).deleteRule(RULE_ID);
    }

    @Test
    void simulateRuleMapsCommandAndResponse() throws Exception {
        CommissionLine line = new CommissionLine(0L, 0L, 501L, CommissionType.DIRECT, 1,
                CalculationMode.RATE_BPS, Money.ofCents(10000L), RateBps.of(500), Money.ofCents(500L));
        when(simulateService.simulate(eq(RULE_ID), any()))
                .thenReturn(new SimulateCommissionResult(List.of(line), Money.ofCents(500L)));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"externalSkuId\":\"SKU-1\",\"externalCategoryId\":\"CAT-1\","
                                + "\"quantity\":2,\"commissionableAmountCents\":10000,"
                                + "\"selfPurchase\":false,"
                                + "\"attributionChain\":[{\"distributorId\":501,\"tierLevel\":1}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.totalCommissionCents").value(500))
                .andExpect(jsonPath("$.data.lines[0].beneficiaryDistributorId").value(501))
                .andExpect(jsonPath("$.data.lines[0].commissionType").value("DIRECT"))
                .andExpect(jsonPath("$.data.lines[0].calculationMode").value("RATE_BPS"))
                .andExpect(jsonPath("$.data.lines[0].commissionableAmountCents").value(10000))
                .andExpect(jsonPath("$.data.lines[0].rateBps").value(500))
                .andExpect(jsonPath("$.data.lines[0].commissionAmountCents").value(500)));

        ArgumentCaptor<SimulateCommissionCommand> captor =
                ArgumentCaptor.forClass(SimulateCommissionCommand.class);
        verify(simulateService).simulate(eq(RULE_ID), captor.capture());
        assertThat(captor.getValue()).isEqualTo(new SimulateCommissionCommand("SKU-1", "CAT-1",
                2, 10000L, false, List.of(new AttributionChainNode(501L, 1))));
    }

    @Test
    void simulateRuleRejectsInvalidQuantity() throws Exception {
        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":0,\"commissionableAmountCents\":10000}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        verifyNoInteractions(simulateService);
    }

    @Test
    void simulateRuleReturns422WhenRuleInvalid() throws Exception {
        when(simulateService.simulate(eq(RULE_ID), any()))
                .thenThrow(new BusinessException(ErrorCode.COMMISSION_RULE_INVALID, "费率越界"));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1,\"commissionableAmountCents\":10000}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42217)));
    }

    @Test
    void listOverridesDelegates() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(commandService.listOverrides(RULE_ID)).thenReturn(List.of(
                overrideView(OVERRIDE_ID, OverrideScopeType.CATEGORY, "CAT-1", false, now)));

        withTenantLogin(() -> mockMvc.perform(
                        get("/api/tenant/v1/commission/rules/11/overrides"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(OVERRIDE_ID))
                .andExpect(jsonPath("$.data[0].scopeType").value("CATEGORY"))
                .andExpect(jsonPath("$.data[0].participate").value(false))
                .andExpect(jsonPath("$.data[0].overrideConfig").doesNotExist()));
        verify(commandService).listOverrides(RULE_ID);
    }

    @Test
    void createOverrideMapsCommand() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRuleOverrideView view = overrideView(OVERRIDE_ID, OverrideScopeType.SKU, "SKU-1", true, now);
        when(commandService.createOverride(eq(RULE_ID), any())).thenReturn(view);

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/overrides")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scopeType\":\"SKU\",\"externalTargetId\":\"SKU-1\","
                                + "\"participate\":true,"
                                + "\"overrideConfig\":{\"strategyType\":\"HYBRID\","
                                + "\"calculationMode\":\"FIXED_AMOUNT\","
                                + "\"levelFixedPerUnit\":{\"1\":300}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(OVERRIDE_ID))
                .andExpect(jsonPath("$.data.scopeType").value("SKU")));

        ArgumentCaptor<CreateOverrideCommand> captor = ArgumentCaptor.forClass(CreateOverrideCommand.class);
        verify(commandService).createOverride(eq(RULE_ID), captor.capture());
        assertThat(captor.getValue()).isEqualTo(new CreateOverrideCommand(OverrideScopeType.SKU, "SKU-1", true,
                new RuleConfigPayload(CommissionStrategyType.HYBRID, CalculationMode.FIXED_AMOUNT,
                        Map.of(), Map.of(), Map.of(1, 300L), Map.of())));
    }

    @Test
    void createOverrideAllowsParticipateFalseWithoutConfig() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(commandService.createOverride(eq(RULE_ID), any())).thenReturn(
                overrideView(OVERRIDE_ID, OverrideScopeType.SKU, "SKU-OFF", false, now));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/overrides")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scopeType\":\"SKU\",\"externalTargetId\":\"SKU-OFF\","
                                + "\"participate\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.participate").value(false)));

        ArgumentCaptor<CreateOverrideCommand> captor = ArgumentCaptor.forClass(CreateOverrideCommand.class);
        verify(commandService).createOverride(eq(RULE_ID), captor.capture());
        assertThat(captor.getValue()).isEqualTo(new CreateOverrideCommand(
                OverrideScopeType.SKU, "SKU-OFF", false, null));
    }

    @Test
    void createOverrideDuplicateReturns409() throws Exception {
        when(commandService.createOverride(eq(RULE_ID), any()))
                .thenThrow(new BusinessException(ErrorCode.COMMISSION_OVERRIDE_EXISTS));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/overrides")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scopeType\":\"SKU\",\"externalTargetId\":\"SKU-1\","
                                + "\"participate\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40905)));
    }

    @Test
    void createOverrideInvalidReturns422() throws Exception {
        when(commandService.createOverride(eq(RULE_ID), any()))
                .thenThrow(new BusinessException(ErrorCode.COMMISSION_RULE_INVALID, "深度超限"));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules/11/overrides")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scopeType\":\"SKU\",\"externalTargetId\":\"SKU-1\","
                                + "\"participate\":false}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42217)));
    }

    @Test
    void updateOverrideMapsCommand() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRuleOverrideView view = overrideView(OVERRIDE_ID, OverrideScopeType.CATEGORY,
                "CAT-2", true, now);
        when(commandService.updateOverride(eq(RULE_ID), eq(OVERRIDE_ID), any())).thenReturn(view);

        withTenantLogin(() -> mockMvc.perform(
                        put("/api/tenant/v1/commission/rules/11/overrides/21")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"scopeType\":\"CATEGORY\",\"externalTargetId\":\"CAT-2\","
                                        + "\"participate\":true,"
                                        + "\"overrideConfig\":{\"calculationMode\":\"RATE_BPS\","
                                        + "\"levelRates\":{\"1\":700}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scopeType").value("CATEGORY")));

        ArgumentCaptor<UpdateOverrideCommand> captor = ArgumentCaptor.forClass(UpdateOverrideCommand.class);
        verify(commandService).updateOverride(eq(RULE_ID), eq(OVERRIDE_ID), captor.capture());
        assertThat(captor.getValue()).isEqualTo(new UpdateOverrideCommand(
                OverrideScopeType.CATEGORY, "CAT-2", true,
                new RuleConfigPayload(null, CalculationMode.RATE_BPS, Map.of(1, 700),
                        Map.of(), Map.of(), Map.of())));
    }

    @Test
    void deleteOverrideDelegates() throws Exception {
        withTenantLogin(() -> mockMvc.perform(
                        delete("/api/tenant/v1/commission/rules/11/overrides/21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0)));
        verify(commandService).deleteOverride(RULE_ID, OVERRIDE_ID);
    }

    @Test
    void listRecordsMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRecordView view = new CommissionRecordView(RECORD_ID, 3001L, 4001L, 2001L,
                CommissionType.DIRECT, 1, 10000L, 500, 500L, 0L, CommissionStatus.PENDING,
                null, now, now, now);
        CommissionRecordQuery expected = new CommissionRecordQuery(3001L, 2001L,
                CommissionStatus.PENDING, CommissionType.DIRECT,
                "reversedAt", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                2, 10, "commissionAmount", "asc");
        when(queryService.pageRecords(expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/commission/records")
                        .param("orderId", "3001")
                        .param("beneficiaryDistributorId", "2001")
                        .param("status", "PENDING")
                        .param("commissionType", "DIRECT")
                        .param("timeField", "reversedAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("pageNo", "2")
                        .param("pageSize", "10")
                        .param("sortBy", "commissionAmount")
                        .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(RECORD_ID))
                .andExpect(jsonPath("$.data.items[0].beneficiaryDistributorId").value(2001))
                .andExpect(jsonPath("$.data.items[0].status").value("PENDING")));
        verify(queryService).pageRecords(expected);
    }

    @Test
    void getRecordDetailReturnsDetailWithReversals() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRecordView record = new CommissionRecordView(RECORD_ID, 3001L, 4001L, 2001L,
                CommissionType.DIRECT, 1, 10000L, 500, 500L, 100L, CommissionStatus.FULLY_REVERSED,
                null, now, now, now);
        CommissionReversalView reversal = new CommissionReversalView(9001L, 6001L, 3001L,
                4001L, RECORD_ID, 2001L, 100L, ReversalSourceStatus.FROZEN, now, now);
        when(queryService.getRecordDetail(RECORD_ID))
                .thenReturn(new CommissionRecordDetailView(record, List.of(reversal)));

        withTenantLogin(() -> mockMvc.perform(
                        get("/api/tenant/v1/commission/records/31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.record.id").value(RECORD_ID))
                .andExpect(jsonPath("$.data.record.reversedAmount").value(100))
                .andExpect(jsonPath("$.data.record.reversedAt[0]").value(2026))
                .andExpect(jsonPath("$.data.record.reversedAt[1]").value(1))
                .andExpect(jsonPath("$.data.reversals[0].id").value(9001))
                .andExpect(jsonPath("$.data.reversals[0].sourceStatus").value("FROZEN")));
        verify(queryService).getRecordDetail(RECORD_ID);
    }

    @Test
    void listReversalsMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionReversalView view = new CommissionReversalView(9001L, 6001L, 3001L,
                4001L, RECORD_ID, 2001L, 200L, ReversalSourceStatus.FROZEN, now, now);
        CommissionReversalQuery expected = new CommissionReversalQuery(3001L, 6001L, 2001L,
                ReversalSourceStatus.FROZEN,
                "createdAt", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                3, 5, "reversalAmount", "desc");
        when(queryService.pageReversals(expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 3, 5));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/commission/reversals")
                        .param("orderId", "3001")
                        .param("reverseOrderId", "6001")
                        .param("beneficiaryDistributorId", "2001")
                        .param("sourceStatus", "FROZEN")
                        .param("timeField", "createdAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("pageNo", "3")
                        .param("pageSize", "5")
                        .param("sortBy", "reversalAmount")
                        .param("sortDir", "desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(3))
                .andExpect(jsonPath("$.data.items[0].id").value(9001))
                .andExpect(jsonPath("$.data.items[0].reversalAmount").value(200))
                .andExpect(jsonPath("$.data.items[0].sourceStatus").value("FROZEN")));
        verify(queryService).pageReversals(expected);
    }

    @Test
    void listEndpointsRejectInvalidQueryParamsWith400() throws Exception {
        com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper recordMapper =
                mock(com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper.class);
        com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper reversalMapper =
                mock(com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper.class);
        CommissionQueryService realService = new CommissionQueryService(recordMapper, reversalMapper);
        MockMvc realMvc = TenantControllerTestSupport.mockMvc(
                new TenantCommissionController(commandService, simulateService, realService, exportExecutor));
        com.ld.dms.common.tenant.TenantContext.setTenantId(TENANT_ID);
        try {
            withTenantLogin(() -> {
                realMvc.perform(get("/api/tenant/v1/commission/records")
                                .param("timeField", "paidAt"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/tenant/v1/commission/records")
                                .param("sortBy", "created_at"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/tenant/v1/commission/records")
                                .param("sortDir", "up"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/tenant/v1/commission/records")
                                .param("from", "2026-01-02T00:00:00")
                                .param("to", "2026-01-01T00:00:00"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/tenant/v1/commission/reversals")
                                .param("timeField", "reversedAt"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/tenant/v1/commission/reversals")
                                .param("sortBy", "commissionAmount"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/tenant/v1/commission/reversals")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-01T00:00:00"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                return null;
            });
        } finally {
            com.ld.dms.common.tenant.TenantContext.clear();
        }
        verifyNoInteractions(recordMapper, reversalMapper);
    }

    @Test
    void readOnlyRecordsRejectsPostWith405() throws Exception {
        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/records"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(40500)));
        verifyNoInteractions(queryService);
    }

    @Test
    void createRuleRejectsBlankRuleName() throws Exception {
        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/commission/rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ruleName\":\"\",\"strategyType\":\"HYBRID\","
                                + "\"ruleConfig\":{\"calculationMode\":\"RATE_BPS\"}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        verifyNoInteractions(commandService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void exportRecordsDelegatesToExecutorWithHeadersAndRowMapping() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        CommissionRecordView view = new CommissionRecordView(RECORD_ID, 3001L, 4001L, 2001L,
                CommissionType.INDIRECT, 2, 10000L, 1250, 1000L, 250L, CommissionStatus.SETTLED,
                LocalDateTime.of(2026, 1, 1, 10, 5, 6), LocalDateTime.of(2026, 1, 1, 11, 7, 8),
                LocalDateTime.of(2026, 1, 1, 9, 0, 0), LocalDateTime.of(2026, 1, 1, 9, 0, 1));
        CommissionRecordQuery expected = new CommissionRecordQuery(3001L, 2001L,
                CommissionStatus.SETTLED, CommissionType.INDIRECT, "settledAt", from, to,
                null, null, "commissionAmount", "asc");
        when(queryService.countRecords(expected)).thenReturn(1L);
        when(queryService.listRecordBatch(expected, 1, CsvExportExecutor.BATCH_SIZE)).thenReturn(List.of(view));

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        ArgumentCaptor<LongSupplier> countCaptor = ArgumentCaptor.forClass(LongSupplier.class);
        ArgumentCaptor<BiFunction<Integer, Integer, List<CommissionRecordView>>> batchCaptor =
                ArgumentCaptor.forClass(BiFunction.class);
        ArgumentCaptor<List<String>> headersCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Function<CommissionRecordView, List<CsvCell>>> rowMapperCaptor =
                ArgumentCaptor.forClass(Function.class);

        withTenantExport(() -> mockMvc.perform(get("/api/tenant/v1/commission/records/export")
                        .param("orderId", "3001")
                        .param("beneficiaryDistributorId", "2001")
                        .param("status", "SETTLED")
                        .param("commissionType", "INDIRECT")
                        .param("timeField", "settledAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "commissionAmount")
                        .param("sortDir", "asc"))
                .andExpect(status().isOk()));

        verify(exportExecutor).export(ctxCaptor.capture(), countCaptor.capture(), batchCaptor.capture(),
                headersCaptor.capture(), rowMapperCaptor.capture(), any(HttpServletResponse.class));
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.TENANT);
        assertThat(ctx.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(ctx.documentType()).isEqualTo("COMMISSION_RECORD");
        assertThat(ctx.fileNamePrefix()).isEqualTo("commission-records");
        assertThat(ctx.filterSummary()).isEqualTo(
                "orderId=3001,beneficiaryDistributorId=2001,status=SETTLED,commissionType=INDIRECT,"
                        + "timeField=settledAt,from=2026-01-01T00:00,to=2026-01-02T00:00,"
                        + "sortBy=commissionAmount,sortDir=asc");
        assertThat(ctx.from()).isEqualTo(from);
        assertThat(ctx.to()).isEqualTo(to);
        assertThat(headersCaptor.getValue()).containsExactly(
                "分润明细ID", "订单ID", "订单行ID", "受益分销商ID", "分润类型", "层级深度",
                "分润基数（元）", "分润比例（%）", "分润金额（元）", "累计冲正金额（元）",
                "状态", "结算完成时间", "全额冲正时间", "生成时间");
        assertThat(countCaptor.getValue().getAsLong()).isEqualTo(1L);
        assertThat(batchCaptor.getValue().apply(1, CsvExportExecutor.BATCH_SIZE)).containsExactly(view);
        verify(queryService).countRecords(expected);
        verify(queryService).listRecordBatch(expected, 1, CsvExportExecutor.BATCH_SIZE);
        assertThat(rowMapperCaptor.getValue().apply(view)).containsExactly(
                CsvCell.text("31"),
                CsvCell.text("3001"),
                CsvCell.text("4001"),
                CsvCell.text("2001"),
                CsvCell.text("INDIRECT"),
                CsvCell.text("2"),
                CsvCell.number("100.00"),
                CsvCell.text("12.50%"),
                CsvCell.number("10.00"),
                CsvCell.number("2.50"),
                CsvCell.text("SETTLED"),
                CsvCell.text("2026-01-01 10:05:06"),
                CsvCell.text("2026-01-01 11:07:08"),
                CsvCell.text("2026-01-01 09:00:00"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void exportReversalsDelegatesToExecutorWithHeadersAndRowMapping() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        CommissionReversalView view = new CommissionReversalView(9101L, 6001L, 3001L,
                4001L, RECORD_ID, 2001L, 200L, ReversalSourceStatus.FROZEN,
                LocalDateTime.of(2026, 1, 2, 3, 4, 5), LocalDateTime.of(2026, 1, 2, 3, 4, 6));
        CommissionReversalQuery expected = new CommissionReversalQuery(3001L, 6001L, 2001L,
                ReversalSourceStatus.FROZEN, "createdAt", from, to, null, null, "reversalAmount", "desc");
        when(queryService.countReversals(expected)).thenReturn(1L);
        when(queryService.listReversalBatch(expected, 1, CsvExportExecutor.BATCH_SIZE)).thenReturn(List.of(view));

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        ArgumentCaptor<LongSupplier> countCaptor = ArgumentCaptor.forClass(LongSupplier.class);
        ArgumentCaptor<BiFunction<Integer, Integer, List<CommissionReversalView>>> batchCaptor =
                ArgumentCaptor.forClass(BiFunction.class);
        ArgumentCaptor<List<String>> headersCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Function<CommissionReversalView, List<CsvCell>>> rowMapperCaptor =
                ArgumentCaptor.forClass(Function.class);

        withTenantExport(() -> mockMvc.perform(get("/api/tenant/v1/commission/reversals/export")
                        .param("orderId", "3001")
                        .param("reverseOrderId", "6001")
                        .param("beneficiaryDistributorId", "2001")
                        .param("sourceStatus", "FROZEN")
                        .param("timeField", "createdAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "reversalAmount")
                        .param("sortDir", "desc"))
                .andExpect(status().isOk()));

        verify(exportExecutor).export(ctxCaptor.capture(), countCaptor.capture(), batchCaptor.capture(),
                headersCaptor.capture(), rowMapperCaptor.capture(), any(HttpServletResponse.class));
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.TENANT);
        assertThat(ctx.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(ctx.documentType()).isEqualTo("COMMISSION_REVERSAL");
        assertThat(ctx.fileNamePrefix()).isEqualTo("commission-reversals");
        assertThat(ctx.filterSummary()).isEqualTo(
                "orderId=3001,reverseOrderId=6001,beneficiaryDistributorId=2001,sourceStatus=FROZEN,"
                        + "timeField=createdAt,from=2026-01-01T00:00,to=2026-01-02T00:00,"
                        + "sortBy=reversalAmount,sortDir=desc");
        assertThat(ctx.from()).isEqualTo(from);
        assertThat(ctx.to()).isEqualTo(to);
        assertThat(headersCaptor.getValue()).containsExactly(
                "冲正流水ID", "逆向订单ID", "订单ID", "订单行ID", "原分润明细ID",
                "受益分销商ID", "冲正金额（元）", "冲正来源状态", "冲正时间");
        assertThat(countCaptor.getValue().getAsLong()).isEqualTo(1L);
        assertThat(batchCaptor.getValue().apply(1, CsvExportExecutor.BATCH_SIZE)).containsExactly(view);
        verify(queryService).countReversals(expected);
        verify(queryService).listReversalBatch(expected, 1, CsvExportExecutor.BATCH_SIZE);
        assertThat(rowMapperCaptor.getValue().apply(view)).containsExactly(
                CsvCell.text("9101"),
                CsvCell.text("6001"),
                CsvCell.text("3001"),
                CsvCell.text("4001"),
                CsvCell.text("31"),
                CsvCell.text("2001"),
                CsvCell.number("2.00"),
                CsvCell.text("FROZEN"),
                CsvCell.text("2026-01-02 03:04:05"));
    }

    @Test
    void exportEndpointsDeclareReadAndExportPermissionsWithAndMode() throws Exception {
        assertExportPermission("exportRecords");
        assertExportPermission("exportReversals");
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() throws Exception {
        assertPermission("listRules", TenantPermission.COMMISSION_RULE_READ);
        assertPermission("getRuleDetail", TenantPermission.COMMISSION_RULE_READ);
        assertPermission("createRule", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("updateRule", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("activateRule", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("deactivateRule", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("deleteRule", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("simulateRule", TenantPermission.COMMISSION_RULE_READ);
        assertPermission("listOverrides", TenantPermission.COMMISSION_RULE_READ);
        assertPermission("createOverride", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("updateOverride", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("deleteOverride", TenantPermission.COMMISSION_RULE_WRITE);
        assertPermission("listRecords", TenantPermission.COMMISSION_RECORD_READ);
        assertPermission("getRecordDetail", TenantPermission.COMMISSION_RECORD_READ);
        assertPermission("listReversals", TenantPermission.COMMISSION_RECORD_READ);
    }

    private void withTenantLogin(Callable<?> action) throws Exception {
        TenantControllerTestSupport.withLogin(OPERATOR_ID, action);
    }

    private static CommissionRuleView ruleView(RuleStatus status, boolean isDefault, LocalDateTime now) {
        return new CommissionRuleView(RULE_ID, "默认规则", 1, CommissionStrategyType.HYBRID,
                new RuleConfigPayload(CommissionStrategyType.HYBRID, CalculationMode.RATE_BPS,
                        Map.of(1, 500, 2, 200), Map.of(1, 300), Map.of(), Map.of()),
                isDefault, status, now, now);
    }

    private static CommissionRuleOverrideView overrideView(long id, OverrideScopeType scopeType,
                                                           String targetId, boolean participate,
                                                           LocalDateTime now) {
        RuleConfigPayload config = participate
                ? new RuleConfigPayload(CommissionStrategyType.HYBRID, CalculationMode.FIXED_AMOUNT,
                        Map.of(), Map.of(), Map.of(1, 300L), Map.of())
                : null;
        return new CommissionRuleOverrideView(id, RULE_ID, scopeType, targetId, participate,
                config, now, now);
    }

    private static void assertPermission(String methodName, TenantPermission permission) throws Exception {
        Method method = java.util.Arrays.stream(TenantCommissionController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permission.code());
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }

    private void withTenantExport(Callable<?> action) throws Exception {
        TenantContext.setTenantId(TENANT_ID);
        try {
            withTenantLogin(action);
        } finally {
            TenantContext.clear();
        }
    }

    private static void assertExportPermission(String methodName) throws Exception {
        Method method = java.util.Arrays.stream(TenantCommissionController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly("commission:record:read", "export:execute");
        assertThat(annotation.mode()).isEqualTo(SaMode.AND);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
