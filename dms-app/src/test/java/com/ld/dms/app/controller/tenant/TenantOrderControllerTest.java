package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.order.application.query.AttributionNodeView;
import com.ld.dms.order.application.query.AttributionSnapshotView;
import com.ld.dms.order.application.query.OrderDetailView;
import com.ld.dms.order.application.query.OrderItemRowView;
import com.ld.dms.order.application.query.OrderItemView;
import com.ld.dms.order.application.query.TenantOrderItemListQuery;
import com.ld.dms.order.application.query.OrderSummaryView;
import com.ld.dms.order.application.query.ReverseOrderSummaryView;
import com.ld.dms.order.application.query.TenantOrderListQuery;
import com.ld.dms.order.application.query.TenantOrderQueryService;
import com.ld.dms.order.application.query.TenantReverseOrderListQuery;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantOrderControllerTest {

    private TenantOrderQueryService tenantOrderQueryService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        tenantOrderQueryService = mock(TenantOrderQueryService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(
                new TenantOrderController(tenantOrderQueryService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void listOrdersMapsQueryParams() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderSummaryView view = new OrderSummaryView(3001L, "ORD3001", "EXT3001", "MALL",
                2001L, "BUYER001", false, 10000L, 500L, 9500L, 0L,
                OrderStatus.PAID, true, null, null, null, createdAt);
        TenantOrderListQuery expected = new TenantOrderListQuery("ORD3001", "EXT3001", 2001L,
                OrderStatus.PAID, true,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0), 2, 10);
        when(tenantOrderQueryService.listOrders(expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        mockMvc.perform(get("/api/tenant/v1/orders")
                        .param("orderNo", "ORD3001")
                        .param("externalOrderNo", "EXT3001")
                        .param("distributorId", "2001")
                        .param("orderStatus", "PAID")
                        .param("settlementHold", "true")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("pageNo", "2")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(TenantControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].orderNo").value("ORD3001"))
                .andExpect(jsonPath("$.data.items[0].orderStatus").value("PAID"));
        verify(tenantOrderQueryService).listOrders(expected);
    }

    @Test
    void listOrdersUsesDefaultPageQueryWhenParamsAbsent() throws Exception {
        TenantOrderListQuery expected = new TenantOrderListQuery(
                null, null, null, null, null, null, null, 1, 20);
        when(tenantOrderQueryService.listOrders(expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        mockMvc.perform(get("/api/tenant/v1/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.pageNo").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(20));
        verify(tenantOrderQueryService).listOrders(expected);
    }

    @Test
    void getOrderDetailReturnsDetailView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderSummaryView summary = new OrderSummaryView(3001L, "ORD3001", "EXT3001", "MALL",
                2001L, "BUYER001", false, 10000L, 500L, 9500L, 0L,
                OrderStatus.RECEIVED, false, now, now.plusDays(7), null, now);
        OrderItemView item = new OrderItemView(4001L, 3001L, "I1", "SKU1", "CAT1", "商品A",
                1, 10000L, 9500L, 0, 0L, now);
        AttributionSnapshotView snapshot = new AttributionSnapshotView(5001L, 3001L, 2001L,
                true, null, List.of(new AttributionNodeView(2001L, 0, 3L, 1, "ACTIVE")), now);
        ReverseOrderSummaryView reverse = new ReverseOrderSummaryView(6001L, "REV6001", "EXTR6001",
                3001L, ReverseType.REFUND_ONLY, ReverseOrderStatus.PROCESSING, 1000L, false, null, now);
        OrderDetailView detail = new OrderDetailView(summary, List.of(item), snapshot, List.of(reverse));
        when(tenantOrderQueryService.getOrderDetail(3001L)).thenReturn(detail);

        mockMvc.perform(get("/api/tenant/v1/orders/3001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.order.orderNo").value("ORD3001"))
                .andExpect(jsonPath("$.data.items[0].skuName").value("商品A"))
                .andExpect(jsonPath("$.data.attributionSnapshot.chain[0].distributorId").value(2001))
                .andExpect(jsonPath("$.data.reverseOrders[0].reverseNo").value("REV6001"));
        verify(tenantOrderQueryService).getOrderDetail(3001L);
    }

    @Test
    void listReverseOrdersMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ReverseOrderSummaryView view = new ReverseOrderSummaryView(6001L, "REV6001", "EXTR6001",
                3001L, ReverseType.RETURN_REFUND, ReverseOrderStatus.REFUNDED, 1000L, true, now, now);
        TenantReverseOrderListQuery expected = new TenantReverseOrderListQuery("REV6001", "EXTR6001",
                3001L, ReverseOrderStatus.REFUNDED, ReverseType.RETURN_REFUND,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0), 1, 5);
        when(tenantOrderQueryService.listReverseOrders(expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 1, 5));

        mockMvc.perform(get("/api/tenant/v1/reverse-orders")
                        .param("reverseNo", "REV6001")
                        .param("externalReverseNo", "EXTR6001")
                        .param("orderId", "3001")
                        .param("status", "REFUNDED")
                        .param("reverseType", "RETURN_REFUND")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("pageSize", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(1))
                .andExpect(jsonPath("$.data.items[0].status").value("REFUNDED"))
                .andExpect(jsonPath("$.data.items[0].reverseType").value("RETURN_REFUND"));
        verify(tenantOrderQueryService).listReverseOrders(expected);
    }

    @Test
    void listOrdersMapsTimeFieldSortByAndSortDir() throws Exception {
        TenantOrderListQuery expected = new TenantOrderListQuery("ORD3001", null, null, null, null,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "paidAt", "totalPaidAmount", "ASC", 1, 20);
        when(tenantOrderQueryService.listOrders(expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        mockMvc.perform(get("/api/tenant/v1/orders")
                        .param("orderNo", "ORD3001")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("timeField", "paidAt")
                        .param("sortBy", "totalPaidAmount")
                        .param("sortDir", "ASC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(tenantOrderQueryService).listOrders(expected);
    }

    @Test
    void listOrdersReturns400WhenTimeFieldInvalid() throws Exception {
        TenantOrderListQuery expected = new TenantOrderListQuery(null, null, null, null, null,
                null, null, "updatedAt", null, null, 1, 20);
        when(tenantOrderQueryService.listOrders(expected))
                .thenThrow(new com.ld.dms.common.error.BusinessException(
                        com.ld.dms.common.error.ErrorCode.BAD_REQUEST, "timeField 非法"));

        mockMvc.perform(get("/api/tenant/v1/orders").param("timeField", "updatedAt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    void listReverseOrdersMapsTimeFieldSortByAndSortDir() throws Exception {
        TenantReverseOrderListQuery expected = new TenantReverseOrderListQuery(null, null, null, null, null,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "appliedAt", "refundAmount", "asc", 1, 20);
        when(tenantOrderQueryService.listReverseOrders(expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        mockMvc.perform(get("/api/tenant/v1/reverse-orders")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("timeField", "appliedAt")
                        .param("sortBy", "refundAmount")
                        .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(tenantOrderQueryService).listReverseOrders(expected);
    }

    @Test
    void listOrderItemsMapsFiltersAndReturnsRowView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderItemRowView row = new OrderItemRowView(4001L, 3001L, "I1", "SKU1", "CAT1", "商品A",
                2, 5000L, 4000L, 0, 0L, "ORD3001", "EXT3001", "MALL", 2001L,
                OrderStatus.PAID, now.minusDays(1), now.minusHours(12), now.minusHours(6),
                now.minusHours(1), now, now);
        TenantOrderItemListQuery expected = new TenantOrderItemListQuery("ORD3001", "EXT3001", 2001L,
                OrderStatus.PAID, false, "SKU1", "CAT1",
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "paidAt", "paidAmount", "ASC", 2, 10);
        when(tenantOrderQueryService.listOrderItems(expected))
                .thenReturn(new PageResult<>(List.of(row), 1L, 2, 10));

        mockMvc.perform(get("/api/tenant/v1/orders/items")
                        .param("orderNo", "ORD3001")
                        .param("externalOrderNo", "EXT3001")
                        .param("distributorId", "2001")
                        .param("orderStatus", "PAID")
                        .param("settlementHold", "false")
                        .param("externalSkuId", "SKU1")
                        .param("externalCategoryId", "CAT1")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("timeField", "paidAt")
                        .param("sortBy", "paidAmount")
                        .param("sortDir", "ASC")
                        .param("pageNo", "2")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].itemId").value(4001))
                .andExpect(jsonPath("$.data.items[0].orderNo").value("ORD3001"))
                .andExpect(jsonPath("$.data.items[0].externalSkuId").value("SKU1"))
                .andExpect(jsonPath("$.data.items[0].paidAmount").value(5000));
        verify(tenantOrderQueryService).listOrderItems(expected);
    }

    @Test
    void listOrderItemsUsesDefaultPageQueryWhenParamsAbsent() throws Exception {
        TenantOrderItemListQuery expected = new TenantOrderItemListQuery(
                null, null, null, null, null, null, null, null, null, null, null, null, 1, 20);
        when(tenantOrderQueryService.listOrderItems(expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        mockMvc.perform(get("/api/tenant/v1/orders/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageNo").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(20));
        verify(tenantOrderQueryService).listOrderItems(expected);
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() throws Exception {
        assertPermission("listOrders", "order:read");
        assertPermission("listOrderItems", "order:read");
        assertPermission("getOrderDetail", "order:read");
        assertPermission("listReverseOrders", "order:read");
    }

    private static void assertPermission(String methodName, String... permissions) throws Exception {
        Method method = java.util.Arrays.stream(TenantOrderController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permissions);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
