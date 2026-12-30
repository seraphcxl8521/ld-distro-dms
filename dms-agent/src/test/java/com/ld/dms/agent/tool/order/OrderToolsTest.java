package com.ld.dms.agent.tool.order;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderToolsTest {

    private static final long TENANT_ID = 7L;
    private static final LocalDateTime EXPECTED_SETTLE_AT = LocalDateTime.of(2026, 7, 15, 0, 0, 0);
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 7, 1, 10, 30, 0);

    private final OrderQueryFacade orderQueryFacade = mock(OrderQueryFacade.class);
    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());
    private final DmsSearchOrdersTool searchOrdersTool =
            new DmsSearchOrdersTool(orderQueryFacade, sanitizer);
    private final DmsGetOrderDetailTool getOrderDetailTool =
            new DmsGetOrderDetailTool(orderQueryFacade, sanitizer);
    private final DmsSearchReverseOrdersTool searchReverseOrdersTool =
            new DmsSearchReverseOrdersTool(orderQueryFacade, sanitizer);

    @Test
    void orderToolsRequireOrderAuthorityAndOrderDomainIntersection() {
        PrincipalContext allowed = principal(Set.of("order:read"), Set.of("order"));
        PrincipalContext missingAuthority = principal(Set.of("settlement:read"), Set.of("order"));
        PrincipalContext missingDomain = principal(Set.of("order:read"), Set.of("settlement"));
        PrincipalContext noDomains = principal(Set.of("order:read"), Set.of());

        for (var tool : List.of(searchOrdersTool, getOrderDetailTool, searchReverseOrdersTool)) {
            assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
            assertThat(tool.channels()).containsExactly(AiToolChannel.MCP);
            assertThat(tool.requiredAuthorities()).containsExactly("order:read");
            assertThat(tool.isVisibleTo(allowed)).isTrue();
            assertThat(tool.isVisibleTo(missingAuthority)).isFalse();
            assertThat(tool.isVisibleTo(missingDomain)).isFalse();
            assertThat(tool.isVisibleTo(noDomains)).isFalse();
            assertThat(tool.isVisibleTo(null)).isFalse();
        }
        AiToolRegistry registry = new AiToolRegistry(
                List.of(searchOrdersTool, getOrderDetailTool, searchReverseOrdersTool));
        assertThat(registry.visibleTools(allowed, AiToolChannel.MCP))
                .extracting(tool -> tool.name())
                .containsExactly("dms_search_orders", "dms_get_order_detail", "dms_search_reverse_orders");
        assertThat(registry.visibleTools(missingDomain, AiToolChannel.MCP)).isEmpty();
        assertThat(registry.visibleTools(allowed, AiToolChannel.ASSISTANT)).isEmpty();
    }

    @Test
    void searchOrdersPagesWithFiltersAndSanitizedSummaries() {
        OrderQueryFacade.OrderSummary summary = orderSummary();
        when(orderQueryFacade.searchOrders(eq(TENANT_ID), any()))
                .thenReturn(new PageResult<>(List.of(summary), 21L, 2, 50));

        ToolExecutionResult result = searchOrdersTool.execute(context(principal(Set.of("order:read"),
                        Set.of("order"))),
                Map.of("orderStatus", "RECEIVED",
                        "settlementHold", true,
                        "distributorId", 88,
                        "from", "2026-07-01T00:00:00",
                        "to", "2026-07-08",
                        "page", 2,
                        "size", 50));

        ArgumentCaptor<OrderQueryFacade.OrderSearchQuery> queryCaptor =
                ArgumentCaptor.forClass(OrderQueryFacade.OrderSearchQuery.class);
        verify(orderQueryFacade).searchOrders(eq(TENANT_ID), queryCaptor.capture());
        OrderQueryFacade.OrderSearchQuery query = queryCaptor.getValue();
        assertThat(query.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(query.settlementHold()).isTrue();
        assertThat(query.distributorId()).isEqualTo(88L);
        assertThat(query.from()).isEqualTo(LocalDateTime.of(2026, 7, 1, 0, 0, 0));
        assertThat(query.to()).isEqualTo(LocalDateTime.of(2026, 7, 8, 0, 0, 0));
        assertThat(query.pageNo()).isEqualTo(2);
        assertThat(query.pageSize()).isEqualTo(50);

        assertThat(result.success()).isTrue();
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsEntry("total", 21L).containsEntry("pageNo", 2).containsEntry("pageSize", 50);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("orderNo", "ORD-20260701-001")
                .containsEntry("orderStatus", OrderStatus.RECEIVED)
                .containsEntry("settlementHold", true)
                .doesNotContainKeys("buyerExternalId");
    }

    @Test
    void searchOrdersRejectsOversizedPageAndInvalidFilters() {
        AiToolContext context = context(principal(Set.of("order:read"), Set.of("order")));

        assertThatThrownBy(() -> searchOrdersTool.execute(context, Map.of("size", 51)))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(400));
        assertThatThrownBy(() -> searchOrdersTool.execute(context, Map.of("orderStatus", "UNKNOWN")))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(400));
        assertThatThrownBy(() -> searchOrdersTool.execute(context, Map.of("from", "not-a-date")))
                .isInstanceOf(AiException.class);
        assertThatThrownBy(() -> searchOrdersTool.execute(null, Map.of()))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(401));
    }

    @Test
    void getOrderDetailReturnsItemsFrozenAttributionAndExpectedSettleTime() {
        OrderQueryFacade.OrderSummary summary = orderSummary();
        OrderQueryFacade.OrderItem item = new OrderQueryFacade.OrderItem(
                501L, 100L, "ext-item-1", "SKU-001", "CAT-01", "领克 01 车模", 1,
                199900L, 189900L, 0, 0L, CREATED_AT);
        OrderQueryFacade.AttributionNode node = new OrderQueryFacade.AttributionNode(88L, 1, 3L, 2, "ACTIVE");
        OrderQueryFacade.AttributionSnapshot snapshot = new OrderQueryFacade.AttributionSnapshot(
                900L, 100L, 88L, false, "v1", List.of(node), CREATED_AT);
        OrderQueryFacade.ReverseOrderSummary reverse = reverseSummary(100L, "ORD-20260701-001",
                OrderStatus.RECEIVED, false, EXPECTED_SETTLE_AT, "REV-001", ReverseOrderStatus.CLOSED);
        when(orderQueryFacade.getOrderDetail(TENANT_ID, 100L)).thenReturn(
                new OrderQueryFacade.OrderDetail(summary, List.of(item), snapshot, List.of(reverse)));

        ToolExecutionResult result = getOrderDetailTool.execute(
                context(principal(Set.of("order:read"), Set.of("order"))), Map.of("orderId", 100));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsEntry("expectedSettleAt", EXPECTED_SETTLE_AT);
        @SuppressWarnings("unchecked")
        Map<String, Object> order = (Map<String, Object>) data.get("order");
        assertThat(order).containsEntry("orderNo", "ORD-20260701-001");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("skuName", "领克 01 车模")
                .containsEntry("commissionableAmount", 189900L);
        @SuppressWarnings("unchecked")
        Map<String, Object> attribution = (Map<String, Object>) data.get("attributionSnapshot");
        assertThat(attribution).containsEntry("directDistributorId", 88L).containsEntry("ruleVersion", "v1");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> chain = (List<Map<String, Object>>) attribution.get("chain");
        assertThat(chain).hasSize(1);
        assertThat(chain.get(0)).containsEntry("distributorId", 88L).containsEntry("tierLevel", 2);
    }

    @Test
    void getOrderDetailValidatesArgumentAndMapsNotFound() {
        AiToolContext context = context(principal(Set.of("order:read"), Set.of("order")));

        assertThatThrownBy(() -> getOrderDetailTool.execute(context, Map.of()))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> assertThat(((AiException) ex).getCode()).isEqualTo(400));

        when(orderQueryFacade.getOrderDetail(TENANT_ID, 404L))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "订单不存在"));
        assertThatThrownBy(() -> getOrderDetailTool.execute(context, Map.of("orderId", 404)))
                .isInstanceOf(AiException.class)
                .satisfies(ex -> {
                    AiException ai = (AiException) ex;
                    assertThat(ai.getCode()).isEqualTo(404);
                    assertThat(ai.getMessage()).isEqualTo("订单不存在");
                });
    }

    @Test
    void searchReverseOrdersHighlightsProcessingBlockersWithOriginalOrder() {
        OrderQueryFacade.ReverseOrderSummary processing = reverseSummary(100L, "ORD-20260701-001",
                OrderStatus.RECEIVED, true, EXPECTED_SETTLE_AT, "REV-001", ReverseOrderStatus.PROCESSING);
        OrderQueryFacade.ReverseOrderSummary closed = reverseSummary(101L, "ORD-20260702-002",
                OrderStatus.PAID, false, null, "REV-002", ReverseOrderStatus.CLOSED);
        when(orderQueryFacade.searchReverseOrders(eq(TENANT_ID), any()))
                .thenReturn(new PageResult<>(List.of(processing, closed), 2L, 1, 20));

        ToolExecutionResult result = searchReverseOrdersTool.execute(
                context(principal(Set.of("order:read"), Set.of("order"))),
                Map.of("orderId", 100, "from", "2026-07-01 00:00:00", "size", 20));

        ArgumentCaptor<OrderQueryFacade.ReverseOrderSearchQuery> queryCaptor =
                ArgumentCaptor.forClass(OrderQueryFacade.ReverseOrderSearchQuery.class);
        verify(orderQueryFacade).searchReverseOrders(eq(TENANT_ID), queryCaptor.capture());
        OrderQueryFacade.ReverseOrderSearchQuery query = queryCaptor.getValue();
        assertThat(query.orderId()).isEqualTo(100L);
        assertThat(query.from()).isEqualTo(LocalDateTime.of(2026, 7, 1, 0, 0, 0));
        assertThat(query.pageNo()).isEqualTo(1);
        assertThat(query.pageSize()).isEqualTo(20);

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) result.data();
        assertThat(data).containsEntry("total", 2L).containsEntry("processingCount", 1);
        assertThat((String) data.get("blockingNote")).contains("PROCESSING");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> blockers = (List<Map<String, Object>>) data.get("processingBlockers");
        assertThat(blockers).hasSize(1);
        assertThat(blockers.get(0))
                .containsEntry("reverseNo", "REV-001")
                .containsEntry("status", ReverseOrderStatus.PROCESSING)
                .containsEntry("orderNo", "ORD-20260701-001")
                .containsEntry("orderStatus", OrderStatus.RECEIVED)
                .containsEntry("settlementHold", true)
                .containsEntry("expectedSettleAt", EXPECTED_SETTLE_AT);
        assertThatThrownBy(() -> searchReverseOrdersTool.execute(
                context(principal(Set.of("order:read"), Set.of("order"))), Map.of("size", 51)))
                .isInstanceOf(AiException.class);
    }

    private static PrincipalContext principal(Set<String> authorities, Set<String> domains) {
        return new PrincipalContext(String.valueOf(TENANT_ID), "7001", "TENANT", authorities,
                Map.of("domains", domains), false, PrincipalContext.ActorType.AGENT);
    }

    private static AiToolContext context(PrincipalContext principal) {
        return new AiToolContext(principal, AiToolChannel.MCP, "client-1", "grant-1");
    }

    private static OrderQueryFacade.OrderSummary orderSummary() {
        return new OrderQueryFacade.OrderSummary(100L, "ORD-20260701-001", "EXT-001", "MALL_A", 88L,
                false, 199900L, 1000L, 189900L, 0L, OrderStatus.RECEIVED, true,
                CREATED_AT, CREATED_AT, CREATED_AT, EXPECTED_SETTLE_AT, null, null, CREATED_AT);
    }

    private static OrderQueryFacade.ReverseOrderSummary reverseSummary(long orderId, String orderNo,
                                                                      OrderStatus orderStatus,
                                                                      Boolean settlementHold,
                                                                      LocalDateTime expectedSettleAt,
                                                                      String reverseNo,
                                                                      ReverseOrderStatus status) {
        return new OrderQueryFacade.ReverseOrderSummary(800L, reverseNo, "EXT-" + reverseNo, orderId,
                orderNo, 88L, orderStatus, settlementHold, expectedSettleAt, ReverseType.REFUND_ONLY,
                status, 5000L, true, CREATED_AT, null, null, CREATED_AT);
    }
}
