package com.ld.dms.agent.tool.workbench;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.settlement.api.SettlementOverviewStats;
import com.ld.dms.settlement.api.SettlementQueryFacade;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DmsWorkbenchOverviewToolTest {

    private final DistributorReadFacade distributorFacade = mock(DistributorReadFacade.class);
    private final OrderQueryFacade orderFacade = mock(OrderQueryFacade.class);
    private final SettlementQueryFacade settlementFacade = mock(SettlementQueryFacade.class);
    private final DmsWorkbenchOverviewTool tool = new DmsWorkbenchOverviewTool(
            distributorFacade, orderFacade, settlementFacade, new PiiSanitizer(new ObjectMapper()));

    @SuppressWarnings("unchecked")
    @Test
    void aggregatesAllSectionsWhenPermissionAndDomainAreBothGranted() {
        when(distributorFacade.countPendingDistributors(7L)).thenReturn(3L);
        when(orderFacade.countProcessingReverseOrders(7L)).thenReturn(2L);
        when(orderFacade.countSettlementHoldOrders(7L)).thenReturn(4L);
        when(settlementFacade.getOverviewStats(7L)).thenReturn(new SettlementOverviewStats(1L, 2L, 3L, 5L));

        ToolExecutionResult result = tool.execute(context(principal(
                Set.of("distributor:read", "order:read", "settlement:read"),
                Set.of("distributor", "order", "settlement"))), Map.of());

        assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        assertThat(tool.name()).isEqualTo("dms_workbench_overview");
        assertThat(result.success()).isTrue();
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data)
                .containsEntry("pendingDistributorCount", 3L)
                .containsEntry("processingReverseOrderCount", 2L)
                .containsEntry("settlementHoldOrderCount", 4L)
                .containsEntry("arrearsAccountCount", 1L)
                .containsEntry("pendingWithdrawCount", 2L)
                .containsEntry("failedPayoutCount", 3L)
                .containsEntry("stuckPayingPayoutCount", 5L);
    }

    @SuppressWarnings("unchecked")
    @Test
    void omitsSectionsForUnauthorizedDomainsWithoutCallingTheirFacades() {
        when(orderFacade.countProcessingReverseOrders(7L)).thenReturn(2L);
        when(orderFacade.countSettlementHoldOrders(7L)).thenReturn(0L);

        ToolExecutionResult result = tool.execute(context(principal(
                Set.of("distributor:read", "order:read", "settlement:read"),
                Set.of("order"))), Map.of());

        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsOnlyKeys("processingReverseOrderCount", "settlementHoldOrderCount")
                .containsEntry("processingReverseOrderCount", 2L)
                .containsEntry("settlementHoldOrderCount", 0L);
        verifyNoInteractions(distributorFacade);
        verifyNoInteractions(settlementFacade);
        verify(orderFacade).countProcessingReverseOrders(7L);
    }

    @Test
    void invisibleAndForbiddenWhenNoDomainIntersectsPermission() {
        PrincipalContext permissionOnly = principal(
                Set.of("distributor:read", "order:read"), Set.of("settlement"));
        assertThat(tool.isVisibleTo(null)).isFalse();
        assertThat(tool.isVisibleTo(principal(Set.of(), Set.of()))).isFalse();
        assertThat(tool.isVisibleTo(permissionOnly)).isFalse();
        assertThat(tool.isVisibleTo(principal(Set.of("order:read"), Set.of("order")))).isTrue();

        assertThatThrownBy(() -> tool.execute(context(permissionOnly), Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);
        verifyNoInteractions(distributorFacade, orderFacade, settlementFacade);
    }

    private static PrincipalContext principal(Set<String> authorities, Set<String> domains) {
        return new PrincipalContext("7", "11", "TENANT", authorities,
                Map.of("domains", domains), false, PrincipalContext.ActorType.AGENT);
    }

    private static AiToolContext context(PrincipalContext principal) {
        return new AiToolContext(principal, AiToolChannel.MCP, "client-1", "grant-1");
    }
}
