package com.ld.dms.agent.tool.distributor;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.distributor.api.DistributorReadFacade.AttributionNode;
import com.ld.dms.distributor.api.DistributorReadFacade.DistributorDetail;
import com.ld.dms.distributor.api.DistributorReadFacade.DistributorSearchQuery;
import com.ld.dms.distributor.api.DistributorReadFacade.DistributorSummary;
import com.ld.dms.distributor.api.DistributorReadFacade.DistributorTree;
import com.ld.dms.distributor.api.DistributorReadFacade.ReparentLog;
import com.ld.dms.distributor.api.DistributorReadFacade.SubtreeNode;
import com.ld.dms.distributor.api.DistributorReadFacade.TierChangeLog;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.TierChangeType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DmsDistributorToolsTest {

    private final DistributorReadFacade facade = mock(DistributorReadFacade.class);
    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());
    private final DmsSearchDistributorsTool searchTool = new DmsSearchDistributorsTool(facade, sanitizer);
    private final DmsGetDistributorDetailTool detailTool = new DmsGetDistributorDetailTool(facade, sanitizer);
    private final DmsGetDistributorTreeTool treeTool = new DmsGetDistributorTreeTool(facade, sanitizer);

    @Test
    void toolsRequirePermissionAndDomainIntersectionForVisibility() {
        for (AiTool tool : List.of(searchTool, detailTool, treeTool)) {
            assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
            assertThat(tool.name()).startsWith("dms_");
            assertThat(tool.requiredAuthorities()).containsExactly("distributor:read");
            assertThat(tool.isVisibleTo(null)).isFalse();
            assertThat(tool.isVisibleTo(principal(Set.of("distributor:read"), Set.of("order")))).isFalse();
            assertThat(tool.isVisibleTo(principal(Set.of("order:read"), Set.of("distributor")))).isFalse();
            assertThat(tool.isVisibleTo(principal(Set.of(), Set.of()))).isFalse();
            assertThat(tool.isVisibleTo(principal(Set.of("distributor:read"), Set.of("distributor")))).isTrue();
        }
    }

    @Test
    void executeRejectsUnauthorizedDomainBeforeTouchingFacade() {
        AiToolContext context = context(principal(Set.of("distributor:read"), Set.of("order")));

        assertThatThrownBy(() -> searchTool.execute(context, Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);
        assertThatThrownBy(() -> detailTool.execute(context, Map.of("distributorId", 5)))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);
        verifyNoInteractions(facade);
    }

    @SuppressWarnings("unchecked")
    @Test
    void searchUsesDefaultPagingAndMasksPii() {
        DistributorSummary summary = new DistributorSummary(5L, "D005", "INV5", "138****1234",
                "张三 13812345678", 3L, 2, 8L, 2, DistributorStatus.ACTIVE, 4,
                LocalDateTime.of(2026, 1, 2, 9, 30));
        when(facade.searchDistributors(eq(7L), any()))
                .thenReturn(new PageResult<>(List.of(summary), 1L, 1, 20));

        ToolExecutionResult result = searchTool.execute(agentContext(),
                Map.of("status", "active", "keyword", "张三"));

        ArgumentCaptor<DistributorSearchQuery> captor = ArgumentCaptor.forClass(DistributorSearchQuery.class);
        verify(facade).searchDistributors(eq(7L), captor.capture());
        DistributorSearchQuery query = captor.getValue();
        assertThat(query.pageNo()).isEqualTo(1);
        assertThat(query.pageSize()).isEqualTo(20);
        assertThat(query.status()).isEqualTo(DistributorStatus.ACTIVE);
        assertThat(query.keyword()).isEqualTo("张三");
        assertThat(query.tierId()).isNull();

        assertThat(result.success()).isTrue();
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsEntry("total", 1L)
                .containsEntry("pageNo", 1)
                .containsEntry("pageSize", 20);
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        assertThat(items).hasSize(1);
        assertThat(items.getFirst())
                .containsEntry("distributorNo", "D005")
                .containsEntry("mobileMasked", "138****1234")
                .containsEntry("nickname", "张三 138****5678")
                .doesNotContainKeys("mobile", "mobileCipher");
    }

    @Test
    void searchRejectsPageSizeAboveFifty() {
        when(facade.searchDistributors(eq(7L), any()))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 50));

        assertThatThrownBy(() -> searchTool.execute(agentContext(), Map.of("size", 51)))
                .isInstanceOf(AiException.class)
                .hasMessageContaining("50")
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(400);
        verify(facade, times(0)).searchDistributors(eq(7L), any());

        toolWithSize50().execute(agentContext(), Map.of("size", 50));
        verify(facade, times(1)).searchDistributors(eq(7L), any());
    }

    @SuppressWarnings("unchecked")
    @Test
    void detailReturnsMaskedDetailWithTierChangeAndReparentLogs() {
        DistributorDetail detail = new DistributorDetail(5L, "D005", "INV5", "139****0000", "李四",
                3L, "1,3", 2, 8L, 2, DistributorStatus.ACTIVE, 100000L, 12, 4,
                LocalDateTime.of(2026, 1, 1, 10, 0), LocalDateTime.of(2026, 2, 1, 10, 0));
        when(facade.getDistributorDetail(7L, 5L)).thenReturn(detail);
        when(facade.listTierChangeLogs(7L, 5L)).thenReturn(List.of(new TierChangeLog(1L, 5L, 2L, 8L,
                TierChangeType.AUTO_UPGRADE, 9L, "达到升级条件", 11L, LocalDateTime.of(2026, 2, 1, 10, 0))));
        when(facade.listReparentLogs(7L, 5L)).thenReturn(List.of(new ReparentLog(2L, 5L, 3L, 4L,
                "1,3", "1,4", 2, "调整归属", 11L, LocalDateTime.of(2026, 2, 2, 10, 0))));

        ToolExecutionResult result = detailTool.execute(agentContext(), Map.of("distributorId", 5));

        assertThat(result.success()).isTrue();
        Map<String, Object> data = (Map<String, Object>) result.data();
        Map<String, Object> distributor = (Map<String, Object>) data.get("distributor");
        assertThat(distributor)
                .containsEntry("distributorNo", "D005")
                .containsEntry("mobileMasked", "139****0000")
                .containsEntry("ancestorPath", "1,3")
                .doesNotContainKeys("mobile", "mobileCipher");
        List<Map<String, Object>> tierLogs = (List<Map<String, Object>>) data.get("tierChangeLogs");
        assertThat(tierLogs).hasSize(1);
        assertThat(tierLogs.getFirst()).containsEntry("changeType", TierChangeType.AUTO_UPGRADE);
        List<Map<String, Object>> reparentLogs = (List<Map<String, Object>>) data.get("reparentLogs");
        assertThat(reparentLogs).hasSize(1);
        assertThat(reparentLogs.getFirst()).containsEntry("newParentId", 4L);
    }

    @SuppressWarnings("unchecked")
    @Test
    void treeReturnsAttributionChainAndMaskedSubtree() {
        DistributorTree tree = new DistributorTree(
                List.of(new AttributionNode(5L, 0, "D005", "李四", "139****0000", 8L, 2,
                        DistributorStatus.ACTIVE)),
                List.of(new SubtreeNode(6L, "D006", "王五", "137****1111", 5L, 1, 8L, 2,
                        DistributorStatus.ACTIVE, 1)));
        when(facade.getDistributorTree(7L, 5L, 2)).thenReturn(tree);

        ToolExecutionResult result = treeTool.execute(agentContext(),
                Map.of("distributorId", 5, "maxRelativeDepth", 2));

        verify(facade).getDistributorTree(7L, 5L, 2);
        Map<String, Object> data = (Map<String, Object>) result.data();
        List<Map<String, Object>> chain = (List<Map<String, Object>>) data.get("attributionChain");
        assertThat(chain).hasSize(1);
        assertThat(chain.getFirst()).containsEntry("distributorId", 5L).containsEntry("mobileMasked", "139****0000");
        List<Map<String, Object>> subtree = (List<Map<String, Object>>) data.get("subtree");
        assertThat(subtree).hasSize(1);
        assertThat(subtree.getFirst()).containsEntry("id", 6L).containsEntry("mobileMasked", "137****1111")
                .doesNotContainKeys("mobile", "mobileCipher");
    }

    private DmsSearchDistributorsTool toolWithSize50() {
        return new DmsSearchDistributorsTool(facade, sanitizer);
    }

    private static PrincipalContext principal(Set<String> authorities, Set<String> domains) {
        return new PrincipalContext("7", "11", "TENANT", authorities,
                Map.of("domains", domains), false, PrincipalContext.ActorType.AGENT);
    }

    private static AiToolContext agentContext() {
        return context(principal(Set.of("distributor:read"), Set.of("distributor")));
    }

    private static AiToolContext context(PrincipalContext principal) {
        return new AiToolContext(principal, AiToolChannel.MCP, "client-1", "grant-1");
    }
}
