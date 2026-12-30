package com.ld.dms.agent.tool.commission;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.commission.api.CommissionQueryFacade;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.application.rule.CommissionRuleOverrideView;
import com.ld.dms.commission.application.rule.CommissionRuleView;
import com.ld.dms.commission.application.rule.SimulateCommissionCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionResult;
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
import com.ld.dms.common.money.Money;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.tenant.api.TenantPermission;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class CommissionToolsTest {

    private static final String RULE_READ = TenantPermission.COMMISSION_RULE_READ.code();
    private static final String RECORD_READ = TenantPermission.COMMISSION_RECORD_READ.code();

    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());

    private static PrincipalContext principal(Set<String> authorities, Set<String> domains) {
        return new PrincipalContext("7", "21", "TENANT", authorities,
                Map.of("domains", domains), false, PrincipalContext.ActorType.AGENT);
    }

    private static AiToolContext context(Set<String> authorities, Set<String> domains) {
        return new AiToolContext(principal(authorities, domains), AiToolChannel.MCP, "mcp-client", "grant-1");
    }

    private static AiToolContext permitted(String authority) {
        return context(Set.of(authority), Set.of("commission"));
    }

    private static Map<String, Object> args(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(ToolExecutionResult result) {
        assertThat(result.success()).isTrue();
        return (Map<String, Object>) result.data();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> data) {
        return (List<Map<String, Object>>) data.get("items");
    }

    private static int errorCode(Throwable ex) {
        return ((AiException) ex).getCode();
    }

    @Test
    void visibilityRequiresBothAuthorityAndCommissionDomain() {
        CommissionQueryFacade facade = mock(CommissionQueryFacade.class);
        DmsListCommissionRulesTool tool = new DmsListCommissionRulesTool(facade, sanitizer);

        assertThat(tool.name()).isEqualTo("dms_list_commission_rules");
        assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        assertThat(tool.requiredAuthorities()).containsExactly(RULE_READ);
        assertThat(tool.channels()).containsExactly(AiToolChannel.MCP);
        assertThat(tool.isVisibleTo(principal(Set.of(RULE_READ), Set.of("commission")))).isTrue();
        assertThat(tool.isVisibleTo(principal(Set.of(RULE_READ), Set.of("settlement")))).isFalse();
        assertThat(tool.isVisibleTo(principal(Set.of("settlement:read"), Set.of("commission")))).isFalse();
        assertThat(tool.isVisibleTo(principal(Set.of(), Set.of()))).isFalse();
        assertThat(tool.isVisibleTo(null)).isFalse();

        assertThatThrownBy(() -> tool.execute(context(Set.of(RULE_READ), Set.of("settlement")), Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(CommissionToolsTest::errorCode)
                .isEqualTo(403);
        assertThatThrownBy(() -> tool.execute(context(Set.of(), Set.of("commission")), Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(CommissionToolsTest::errorCode)
                .isEqualTo(403);
        verify(facade, never()).listRules(anyLong(), any(), anyInt(), anyInt());

        DmsSimulateCommissionTool simulate = new DmsSimulateCommissionTool(facade, sanitizer);
        assertThat(simulate.name()).isEqualTo("dms_simulate_commission");
        assertThat(simulate.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        assertThat(simulate.requiredAuthorities()).containsExactly(RULE_READ);
        assertThat(simulate.isVisibleTo(principal(Set.of(RECORD_READ), Set.of("commission")))).isFalse();
        assertThatThrownBy(() -> simulate.execute(context(Set.of(RECORD_READ), Set.of("commission")), Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(CommissionToolsTest::errorCode)
                .isEqualTo(403);
        verifyNoMoreInteractions(facade);

        DmsSearchCommissionRecordsTool records = new DmsSearchCommissionRecordsTool(facade, sanitizer);
        assertThat(records.name()).isEqualTo("dms_search_commission_records");
        assertThat(records.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        assertThat(records.requiredAuthorities()).containsExactly(RECORD_READ);
        assertThat(records.isVisibleTo(principal(Set.of(RECORD_READ), Set.of("commission")))).isTrue();
        assertThat(records.isVisibleTo(principal(Set.of(RULE_READ), Set.of("commission")))).isFalse();
        assertThat(records.isVisibleTo(principal(Set.of(RECORD_READ), Set.of("order")))).isFalse();
        assertThatThrownBy(() -> records.execute(context(Set.of(RULE_READ), Set.of("commission")), Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(CommissionToolsTest::errorCode)
                .isEqualTo(403);
        verifyNoMoreInteractions(facade);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listRulesAttachesOverridesAndHonorsPaginationCeiling() {
        CommissionQueryFacade facade = mock(CommissionQueryFacade.class);
        RuleConfigPayload ruleConfig = new RuleConfigPayload(CommissionStrategyType.HYBRID, CalculationMode.RATE_BPS,
                Map.of(1, 800, 2, 300), Map.of(1, 500), Map.of(), Map.of());
        LocalDateTime ruleTime = LocalDateTime.of(2026, 12, 1, 9, 0);
        CommissionRuleView rule = new CommissionRuleView(101L, "默认分润规则", 3, CommissionStrategyType.HYBRID,
                ruleConfig, true, RuleStatus.ACTIVE, ruleTime, ruleTime);
        RuleConfigPayload overrideConfig = new RuleConfigPayload(CommissionStrategyType.TIER_DIFF,
                CalculationMode.FIXED_AMOUNT, Map.of(), Map.of(1, 200), Map.of(), Map.of(2, 150L));
        CommissionRuleOverrideView skuOverride = new CommissionRuleOverrideView(201L, 101L, OverrideScopeType.SKU,
                "SKU-001", true, overrideConfig, ruleTime, ruleTime);
        CommissionRuleOverrideView categoryOverride = new CommissionRuleOverrideView(202L, 101L,
                OverrideScopeType.CATEGORY, "CAT-9", false, null, null, null);
        when(facade.listRules(7L, null, 1, 20)).thenReturn(new PageResult<>(List.of(rule), 1L, 1, 20));
        when(facade.listRuleOverrides(7L, 101L)).thenReturn(List.of(skuOverride, categoryOverride));
        DmsListCommissionRulesTool tool = new DmsListCommissionRulesTool(facade, sanitizer);

        ToolExecutionResult execution = tool.execute(permitted(RULE_READ), Map.of());

        Map<String, Object> data = data(execution);
        assertThat(data).containsEntry("amountUnit", "CENT").containsEntry("total", 1L)
                .containsEntry("page", 1).containsEntry("size", 20);
        List<Map<String, Object>> rows = items(data);
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.getFirst();
        assertThat(row).containsEntry("ruleId", 101L)
                .containsEntry("ruleName", "默认分润规则")
                .containsEntry("version", 3)
                .containsEntry("strategyType", "HYBRID")
                .containsEntry("isDefault", true)
                .containsEntry("status", "ACTIVE")
                .containsEntry("createdAt", "2026-12-01T09:00:00")
                .containsEntry("updatedAt", "2026-12-01T09:00:00");
        Map<String, Object> config = (Map<String, Object>) row.get("ruleConfig");
        assertThat(config).containsEntry("strategyType", "HYBRID").containsEntry("calculationMode", "RATE_BPS");
        assertThat((Map<String, Object>) config.get("levelRates")).containsEntry("1", 800).containsEntry("2", 300);
        assertThat((Map<String, Object>) config.get("tierDiffRates")).containsEntry("1", 500);
        assertThat((Map<String, Object>) config.get("levelFixedPerUnitCents")).isEmpty();
        assertThat((Map<String, Object>) config.get("tierDiffFixedPerUnitCents")).isEmpty();
        List<Map<String, Object>> overrides = (List<Map<String, Object>>) row.get("overrides");
        assertThat(overrides).hasSize(2);
        assertThat(overrides.get(0)).containsEntry("overrideId", 201L).containsEntry("ruleId", 101L)
                .containsEntry("scopeType", "SKU").containsEntry("externalTargetId", "SKU-001")
                .containsEntry("participate", true);
        Map<String, Object> overrideConfigMap = (Map<String, Object>) overrides.get(0).get("overrideConfig");
        assertThat(overrideConfigMap).containsEntry("strategyType", "TIER_DIFF")
                .containsEntry("calculationMode", "FIXED_AMOUNT");
        assertThat((Map<String, Object>) overrideConfigMap.get("tierDiffRates")).containsEntry("1", 200);
        assertThat((Map<String, Object>) overrideConfigMap.get("tierDiffFixedPerUnitCents")).containsEntry("2", 150L);
        assertThat(overrides.get(1)).containsEntry("overrideId", 202L).containsEntry("scopeType", "CATEGORY")
                .containsEntry("participate", false).containsEntry("overrideConfig", null);

        when(facade.listRules(7L, null, 2, 50)).thenReturn(new PageResult<>(List.of(), 0L, 2, 50));
        ToolExecutionResult second = tool.execute(permitted(RULE_READ), Map.of("page", 2, "size", 50));
        assertThat(data(second)).containsEntry("page", 2).containsEntry("size", 50).containsEntry("total", 0L);

        assertThatThrownBy(() -> tool.execute(permitted(RULE_READ), Map.of("size", 51)))
                .isInstanceOf(AiException.class)
                .extracting(CommissionToolsTest::errorCode)
                .isEqualTo(400);
    }

    @Test
    void simulateDelegatesPureMemoryCalculationWithAttributionChain() {
        CommissionQueryFacade facade = mock(CommissionQueryFacade.class);
        SimulateCommissionResult result = new SimulateCommissionResult(List.of(
                new CommissionLine(0L, 0L, 31L, CommissionType.DIRECT, 1, CalculationMode.RATE_BPS,
                        Money.ofCents(10000), RateBps.of(800), Money.ofCents(800)),
                new CommissionLine(0L, 0L, 32L, CommissionType.TIER_DIFF, 2, CalculationMode.FIXED_AMOUNT,
                        Money.ofCents(10000), RateBps.ZERO, Money.ofCents(150))),
                Money.ofCents(950));
        when(facade.simulate(eq(7L), eq(101L), any(SimulateCommissionCommand.class))).thenReturn(result);
        DmsSimulateCommissionTool tool = new DmsSimulateCommissionTool(facade, sanitizer);

        ToolExecutionResult execution = tool.execute(permitted(RULE_READ), args(
                "ruleId", 101L,
                "externalSkuId", "SKU-001",
                "externalCategoryId", "CAT-9",
                "quantity", 2,
                "commissionableAmountCents", 10000,
                "selfPurchase", true,
                "attributionChain", List.of(
                        Map.of("distributorId", 31, "tierLevel", 1),
                        Map.of("distributorId", 32, "tierLevel", 2))));

        ArgumentCaptor<SimulateCommissionCommand> captor = ArgumentCaptor.forClass(SimulateCommissionCommand.class);
        verify(facade).simulate(eq(7L), eq(101L), captor.capture());
        verifyNoMoreInteractions(facade);
        SimulateCommissionCommand command = captor.getValue();
        assertThat(command.externalSkuId()).isEqualTo("SKU-001");
        assertThat(command.externalCategoryId()).isEqualTo("CAT-9");
        assertThat(command.quantity()).isEqualTo(2);
        assertThat(command.commissionableAmountCents()).isEqualTo(10000L);
        assertThat(command.selfPurchase()).isTrue();
        assertThat(command.attributionChain()).containsExactly(
                new AttributionChainNode(31L, 1), new AttributionChainNode(32L, 2));

        Map<String, Object> data = data(execution);
        assertThat(data).containsEntry("ruleId", 101L).containsEntry("amountUnit", "CENT")
                .containsEntry("totalCommissionCents", 950L);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines = (List<Map<String, Object>>) data.get("lines");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).containsEntry("beneficiaryDistributorId", 31L)
                .containsEntry("commissionType", "DIRECT")
                .containsEntry("depthLevel", 1)
                .containsEntry("calculationMode", "RATE_BPS")
                .containsEntry("commissionableAmountCents", 10000L)
                .containsEntry("rateBps", 800)
                .containsEntry("commissionAmountCents", 800L);
        assertThat(lines.get(1)).containsEntry("beneficiaryDistributorId", 32L)
                .containsEntry("commissionType", "TIER_DIFF")
                .containsEntry("calculationMode", "FIXED_AMOUNT")
                .containsEntry("rateBps", 0)
                .containsEntry("commissionAmountCents", 150L);
    }

    @Test
    void simulateRejectsMissingOrMalformedArguments() {
        CommissionQueryFacade facade = mock(CommissionQueryFacade.class);
        DmsSimulateCommissionTool tool = new DmsSimulateCommissionTool(facade, sanitizer);
        AiToolContext ctx = permitted(RULE_READ);

        assertThatThrownBy(() -> tool.execute(ctx, Map.of("commissionableAmountCents", 100)))
                .isInstanceOf(AiException.class).extracting(CommissionToolsTest::errorCode).isEqualTo(400);
        assertThatThrownBy(() -> tool.execute(ctx, Map.of("ruleId", 101)))
                .isInstanceOf(AiException.class).extracting(CommissionToolsTest::errorCode).isEqualTo(400);
        assertThatThrownBy(() -> tool.execute(ctx, args("ruleId", 101, "commissionableAmountCents", -1)))
                .isInstanceOf(AiException.class).extracting(CommissionToolsTest::errorCode).isEqualTo(400);
        assertThatThrownBy(() -> tool.execute(ctx, args("ruleId", 101, "commissionableAmountCents", 100,
                "quantity", 0)))
                .isInstanceOf(AiException.class).extracting(CommissionToolsTest::errorCode).isEqualTo(400);
        assertThatThrownBy(() -> tool.execute(ctx, args("ruleId", 101, "commissionableAmountCents", 100,
                "attributionChain", "not-an-array")))
                .isInstanceOf(AiException.class).extracting(CommissionToolsTest::errorCode).isEqualTo(400);
        assertThatThrownBy(() -> tool.execute(ctx, args("ruleId", 101, "commissionableAmountCents", 100,
                "attributionChain", List.of(Map.of("distributorId", 31)))))
                .isInstanceOf(AiException.class).extracting(CommissionToolsTest::errorCode).isEqualTo(400);
        assertThatThrownBy(() -> tool.execute(ctx, args("ruleId", 101, "commissionableAmountCents", 100,
                "attributionChain", List.of(Map.of("distributorId", 31, "tierLevel", 0)))))
                .isInstanceOf(AiException.class).extracting(CommissionToolsTest::errorCode).isEqualTo(400);
        verifyNoMoreInteractions(facade);
    }

    @Test
    void searchRecordsSupportsForwardRecordsWithFiltersAndPagination() {
        CommissionQueryFacade facade = mock(CommissionQueryFacade.class);
        LocalDateTime created = LocalDateTime.of(2026, 12, 10, 8, 30);
        CommissionRecordView record = new CommissionRecordView(501L, 9001L, 9101L, 31L, CommissionType.DIRECT, 1,
                10000L, 800, 800L, 200L, CommissionStatus.SETTLED,
                LocalDateTime.of(2026, 12, 12, 0, 0), null, created, created);
        when(facade.pageRecords(eq(7L), any(CommissionRecordQuery.class)))
                .thenReturn(new PageResult<>(List.of(record), 1L, 2, 50));
        DmsSearchCommissionRecordsTool tool = new DmsSearchCommissionRecordsTool(facade, sanitizer);

        ToolExecutionResult execution = tool.execute(permitted(RECORD_READ), args(
                "orderId", 9001L,
                "beneficiaryDistributorId", 31,
                "status", "settled",
                "commissionType", "DIRECT",
                "timeField", "settledAt",
                "from", "2026-12-01T00:00:00",
                "to", "2026-12-31T00:00:00",
                "sortBy", "commissionAmount",
                "sortDir", "asc",
                "page", 2,
                "size", 50));

        ArgumentCaptor<CommissionRecordQuery> captor = ArgumentCaptor.forClass(CommissionRecordQuery.class);
        verify(facade).pageRecords(eq(7L), captor.capture());
        CommissionRecordQuery query = captor.getValue();
        assertThat(query.orderId()).isEqualTo(9001L);
        assertThat(query.beneficiaryDistributorId()).isEqualTo(31L);
        assertThat(query.status()).isEqualTo(CommissionStatus.SETTLED);
        assertThat(query.commissionType()).isEqualTo(CommissionType.DIRECT);
        assertThat(query.timeField()).isEqualTo("settledAt");
        assertThat(query.from()).isEqualTo(LocalDateTime.of(2026, 12, 1, 0, 0));
        assertThat(query.to()).isEqualTo(LocalDateTime.of(2026, 12, 31, 0, 0));
        assertThat(query.pageNo()).isEqualTo(2);
        assertThat(query.pageSize()).isEqualTo(50);
        assertThat(query.sortBy()).isEqualTo("commissionAmount");
        assertThat(query.sortDir()).isEqualTo("ASC");

        Map<String, Object> data = data(execution);
        assertThat(data).containsEntry("recordType", "RECORD").containsEntry("amountUnit", "CENT")
                .containsEntry("total", 1L).containsEntry("page", 2).containsEntry("size", 50);
        Map<String, Object> row = items(data).getFirst();
        assertThat(row).containsEntry("recordId", 501L)
                .containsEntry("orderId", 9001L)
                .containsEntry("orderItemId", 9101L)
                .containsEntry("beneficiaryDistributorId", 31L)
                .containsEntry("commissionType", "DIRECT")
                .containsEntry("depthLevel", 1)
                .containsEntry("commissionableAmountCents", 10000L)
                .containsEntry("rateBps", 800)
                .containsEntry("commissionAmountCents", 800L)
                .containsEntry("reversedAmountCents", 200L)
                .containsEntry("status", "SETTLED")
                .containsEntry("settledAt", "2026-12-12T00:00:00")
                .containsEntry("reversedAt", null)
                .containsEntry("createdAt", "2026-12-10T08:30:00")
                .containsEntry("updatedAt", "2026-12-10T08:30:00");
    }

    @Test
    void searchRecordsSupportsReversalFlows() {
        CommissionQueryFacade facade = mock(CommissionQueryFacade.class);
        LocalDateTime created = LocalDateTime.of(2026, 12, 20, 14, 0);
        CommissionReversalView reversal = new CommissionReversalView(601L, 7001L, 9001L, 9101L, 501L, 31L, 300L,
                ReversalSourceStatus.SETTLED, created, created);
        when(facade.pageReversals(eq(7L), any(CommissionReversalQuery.class)))
                .thenReturn(new PageResult<>(List.of(reversal), 1L, 1, 20));
        DmsSearchCommissionRecordsTool tool = new DmsSearchCommissionRecordsTool(facade, sanitizer);

        ToolExecutionResult execution = tool.execute(permitted(RECORD_READ), args(
                "recordType", "reversal",
                "reverseOrderId", 7001L,
                "orderId", 9001,
                "beneficiaryDistributorId", 31L));

        ArgumentCaptor<CommissionReversalQuery> captor = ArgumentCaptor.forClass(CommissionReversalQuery.class);
        verify(facade).pageReversals(eq(7L), captor.capture());
        verify(facade, never()).pageRecords(anyLong(), any());
        CommissionReversalQuery query = captor.getValue();
        assertThat(query.reverseOrderId()).isEqualTo(7001L);
        assertThat(query.orderId()).isEqualTo(9001L);
        assertThat(query.beneficiaryDistributorId()).isEqualTo(31L);
        assertThat(query.sourceStatus()).isNull();
        assertThat(query.pageNo()).isEqualTo(1);
        assertThat(query.pageSize()).isEqualTo(20);

        Map<String, Object> data = data(execution);
        assertThat(data).containsEntry("recordType", "REVERSAL").containsEntry("amountUnit", "CENT")
                .containsEntry("total", 1L).containsEntry("page", 1).containsEntry("size", 20);
        Map<String, Object> row = items(data).getFirst();
        assertThat(row).containsEntry("reversalId", 601L)
                .containsEntry("reverseOrderId", 7001L)
                .containsEntry("orderId", 9001L)
                .containsEntry("orderItemId", 9101L)
                .containsEntry("commissionRecordId", 501L)
                .containsEntry("beneficiaryDistributorId", 31L)
                .containsEntry("reversalAmountCents", 300L)
                .containsEntry("sourceStatus", "SETTLED")
                .containsEntry("createdAt", "2026-12-20T14:00:00")
                .containsEntry("updatedAt", "2026-12-20T14:00:00");
    }

    @Test
    void searchRecordsRejectsInvalidFiltersAndOversizedPagination() {
        CommissionQueryFacade facade = mock(CommissionQueryFacade.class);
        DmsSearchCommissionRecordsTool tool = new DmsSearchCommissionRecordsTool(facade, sanitizer);
        AiToolContext ctx = permitted(RECORD_READ);

        List<Map<String, Object>> invalidArguments = List.of(
                Map.of("size", 51),
                Map.of("status", "UNKNOWN"),
                Map.of("timeField", "paidAt"),
                Map.of("sortBy", "outcome"),
                Map.of("sortDir", "sideways"),
                Map.of("recordType", "OTHER"),
                Map.of("commissionType", "DIRECT", "recordType", "REVERSAL"),
                Map.of("reverseOrderId", 1, "recordType", "RECORD"),
                Map.of("status", "PENDING", "recordType", "REVERSAL"),
                Map.of("from", "2026-12-31T00:00:00", "to", "2026-12-01T00:00:00"),
                Map.of("from", "not-a-time"),
                Map.of("orderId", 0));
        for (Map<String, Object> args : invalidArguments) {
            assertThatThrownBy(() -> tool.execute(ctx, args))
                    .as("arguments %s", args)
                    .isInstanceOf(AiException.class)
                    .extracting(CommissionToolsTest::errorCode)
                    .isEqualTo(400);
        }
        verify(facade, never()).pageRecords(anyLong(), any());
        verify(facade, never()).pageReversals(anyLong(), any());
    }
}
