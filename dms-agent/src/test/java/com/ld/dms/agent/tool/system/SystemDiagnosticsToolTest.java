package com.ld.dms.agent.tool.system;

import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.integration.api.IntegrationQueryFacade;
import com.ld.dms.integration.application.callback.CallbackLogItemView;
import com.ld.dms.integration.application.callback.CallbackLogQuery;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackProcessStatus;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemDiagnosticsToolTest {

    private static final long TENANT_ID = 7L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 7, 1, 10, 30, 0);

    private final TenantQueryFacade tenantQueryFacade = mock(TenantQueryFacade.class);
    private final IntegrationQueryFacade integrationQueryFacade = mock(IntegrationQueryFacade.class);
    private final KnowledgeSearchService knowledgeSearchService = mock(KnowledgeSearchService.class);
    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());
    private final DmsSearchSystemDiagnosticsTool tool = new DmsSearchSystemDiagnosticsTool(
            tenantQueryFacade, integrationQueryFacade, knowledgeSearchService, sanitizer);

    @Test
    void toolRequiresSystemDomainGrant() {
        assertThat(tool.name()).isEqualTo("dms_search_system_diagnostics");
        assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        assertThat(tool.channels()).containsExactly(AiToolChannel.MCP);

        assertThat(tool.isVisibleTo(principal(Set.of("tenant:setting:read"), Set.of("system")))).isTrue();
        assertThat(tool.isVisibleTo(principal(Set.of("order:read"), Set.of("order")))).isFalse();
        assertThat(tool.isVisibleTo(principal(Set.of("tenant:setting:read"), Set.of("order")))).isFalse();
        assertThat(tool.isVisibleTo(principal(Set.of("tenant:setting:read"), Set.of()))).isFalse();
        assertThat(tool.isVisibleTo(null)).isFalse();
    }

    @Test
    void tenantSettingsModeRequiresSettingReadAndReturnsSnapshot() {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(
                new TenantSettingSnapshot(TENANT_ID, true, false, 15, 3, 10000L, 200, 500000L));

        ToolExecutionResult result = tool.execute(
                context(principal(Set.of("tenant:setting:read"), Set.of("system"))),
                Map.of("mode", "tenant_settings"));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsEntry("mode", "tenant_settings")
                .containsEntry("tenantId", TENANT_ID)
                .containsEntry("autoApproveDistributor", true)
                .containsEntry("selfPurchaseCommission", false)
                .containsEntry("settlementWindowDays", 15)
                .containsEntry("maxCommissionDepth", 3)
                .containsEntry("withdrawMinAmount", 10000L)
                .containsEntry("withdrawFeeRateBps", 200)
                .containsEntry("withdrawAutoApproveLimit", 500000L);

        AiToolContext context = context(principal(Set.of(), Set.of("system")));
        assertThatThrownBy(() -> tool.execute(context, Map.of("mode", "tenant_settings")))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(403));

        when(tenantQueryFacade.getTenantSetting(404L)).thenThrow(
                new BusinessException(ErrorCode.NOT_FOUND, "租户配置不存在"));
        assertThatThrownBy(() -> tool.execute(
                context(new PrincipalContext("404", "7001", "TENANT",
                        Set.of("tenant:setting:read"), Map.of("domains", Set.of("system")),
                        false, PrincipalContext.ActorType.AGENT)),
                Map.of("mode", "tenant_settings")))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(404));
    }

    @Test
    void failedCallbacksModeReturnsSafeSummaryWithoutSecretsOrRawPii() {
        CallbackLogItemView view = new CallbackLogItemView(88L, "MALL_A", "evt-1",
                CallbackEventType.ORDER_PAID, CallbackProcessStatus.FAILED,
                "回调签名校验失败，买家手机 13812345678", CREATED_AT, CREATED_AT);
        when(integrationQueryFacade.pageFailedCallbacks(eq(TENANT_ID), any()))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 50));

        ToolExecutionResult result = tool.execute(
                context(principal(Set.of("tenant:setting:read"), Set.of("system"))),
                Map.of("mode", "failed_callbacks",
                        "channelCode", "MALL_A",
                        "eventType", "ORDER_PAID",
                        "eventId", "evt-1",
                        "from", "2026-07-01T00:00:00",
                        "to", "2026-07-31T00:00:00",
                        "page", 2,
                        "size", 50));

        ArgumentCaptor<CallbackLogQuery> queryCaptor = ArgumentCaptor.forClass(CallbackLogQuery.class);
        verify(integrationQueryFacade).pageFailedCallbacks(eq(TENANT_ID), queryCaptor.capture());
        CallbackLogQuery query = queryCaptor.getValue();
        assertThat(query.channelCode()).isEqualTo("MALL_A");
        assertThat(query.eventType()).isEqualTo(CallbackEventType.ORDER_PAID);
        assertThat(query.processStatus()).isNull();
        assertThat(query.eventId()).isEqualTo("evt-1");
        assertThat(query.from()).isEqualTo(LocalDateTime.of(2026, 7, 1, 0, 0, 0));
        assertThat(query.to()).isEqualTo(LocalDateTime.of(2026, 7, 31, 0, 0, 0));
        assertThat(query.pageNo()).isEqualTo(2);
        assertThat(query.pageSize()).isEqualTo(50);

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsEntry("mode", "failed_callbacks")
                .containsEntry("total", 1L)
                .doesNotContainKeys("payloadJson", "resultSummaryJson", "extraJson", "signature", "secret");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        assertThat(items).hasSize(1);
        Map<String, Object> item = items.get(0);
        assertThat(item).containsEntry("id", 88L)
                .containsEntry("channelCode", "MALL_A")
                .containsEntry("eventId", "evt-1")
                .containsEntry("processStatus", CallbackProcessStatus.FAILED)
                .doesNotContainKeys("payloadJson", "extraJson", "resultSummaryJson");
        assertThat((String) item.get("errorMessage"))
                .contains("138****5678")
                .doesNotContain("13812345678");
        assertThat(item.keySet()).containsExactly(
                "id", "channelCode", "eventId", "eventType", "processStatus", "errorMessage",
                "createdAt", "updatedAt");

        AiToolContext noAuthority = context(principal(Set.of(), Set.of("system")));
        assertThatThrownBy(() -> tool.execute(noAuthority, Map.of("mode", "failed_callbacks")))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(403));
        AiToolContext allowed = context(principal(Set.of("tenant:setting:read"), Set.of("system")));
        assertThatThrownBy(() -> tool.execute(allowed, Map.of("mode", "failed_callbacks", "eventType", "NOPE")))
                .isInstanceOf(AiException.class);
        assertThatThrownBy(() -> tool.execute(allowed, Map.of("mode", "failed_callbacks", "size", 51)))
                .isInstanceOf(AiException.class);
    }

    @Test
    void helpDocsModeSearchesWithTenantAudienceAndSanitizesContent() {
        KnowledgeModels.Chunk chunk = new KnowledgeModels.Chunk("order-1", "order", "订单手册",
                "section-1", "结算挂起", "order", "help", 3,
                "PROCESSING 逆向单会挂起结算，联系买家 13812345678 核对。", List.of("TENANT"));
        when(knowledgeSearchService.search(any(), eq("结算挂起怎么排查"), eq("order"), anyInt(), anyList()))
                .thenReturn(new KnowledgeModels.SearchResult(
                        List.of(new KnowledgeModels.SearchHit(chunk, 4.5)), "BM25"));
        when(knowledgeSearchService.lookupPermittedRoutes(any(), eq("结算挂起怎么排查"), anyInt()))
                .thenReturn(List.of(new KnowledgeModels.Route("/tenant/orders", "分销订单", "order",
                        List.of("order:read"), List.of("TENANT"), List.of(), false)));

        PrincipalContext superScopePrincipal = new PrincipalContext(String.valueOf(TENANT_ID), "7001",
                "TENANT", Set.of(), Map.of("domains", Set.of("system")), true, PrincipalContext.ActorType.AGENT);
        ToolExecutionResult result = tool.execute(context(superScopePrincipal),
                Map.of("mode", "help_docs",
                        "query", "结算挂起怎么排查",
                        "module", "order",
                        "limit", 5));

        ArgumentCaptor<PrincipalContext> principalCaptor = ArgumentCaptor.forClass(PrincipalContext.class);
        verify(knowledgeSearchService).search(principalCaptor.capture(), eq("结算挂起怎么排查"),
                eq("order"), eq(5), eq(List.of()));
        PrincipalContext searchPrincipal = principalCaptor.getValue();
        assertThat(searchPrincipal.audience()).isEqualTo("TENANT");
        assertThat(searchPrincipal.superScope()).isFalse();
        assertThat(searchPrincipal.tenantId()).isEqualTo(String.valueOf(TENANT_ID));
        assertThat(searchPrincipal.actorType()).isEqualTo(PrincipalContext.ActorType.AGENT);

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsEntry("mode", "help_docs")
                .containsEntry("searchMode", "BM25")
                .containsEntry("query", "结算挂起怎么排查")
                .containsEntry("module", "order");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> hits = (List<Map<String, Object>>) data.get("hits");
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0)).containsEntry("docTitle", "订单手册")
                .containsEntry("sectionTitle", "结算挂起")
                .containsEntry("referenceId", "order#section-1")
                .containsEntry("score", 4.5);
        assertThat((String) hits.get(0).get("content"))
                .contains("138****5678")
                .doesNotContain("13812345678");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> routes = (List<Map<String, Object>>) data.get("routes");
        assertThat(routes).hasSize(1);
        assertThat(routes.get(0)).containsEntry("path", "/tenant/orders")
                .containsEntry("title", "分销订单")
                .containsEntry("module", "order");

        AiToolContext context = context(superScopePrincipal);
        assertThatThrownBy(() -> tool.execute(context, Map.of("mode", "help_docs")))
                .isInstanceOf(AiException.class);
        assertThatThrownBy(() -> tool.execute(context, Map.of("mode", "help_docs",
                "query", "结算挂起怎么排查", "limit", 11)))
                .isInstanceOf(AiException.class);
    }

    @Test
    void unknownModeIsRejected() {
        AiToolContext context = context(principal(Set.of("tenant:setting:read"), Set.of("system")));

        assertThatThrownBy(() -> tool.execute(context, Map.of("mode", "other")))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(400));
        assertThatThrownBy(() -> tool.execute(context, Map.of()))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(400));
        assertThatThrownBy(() -> tool.execute(null, Map.of("mode", "tenant_settings")))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(401));
    }

    private static PrincipalContext principal(Set<String> authorities, Set<String> domains) {
        return new PrincipalContext(String.valueOf(TENANT_ID), "7001", "TENANT", authorities,
                Map.of("domains", domains), false, PrincipalContext.ActorType.AGENT);
    }

    private static AiToolContext context(PrincipalContext principal) {
        return new AiToolContext(principal, AiToolChannel.MCP, "client-1", "grant-1");
    }
}
