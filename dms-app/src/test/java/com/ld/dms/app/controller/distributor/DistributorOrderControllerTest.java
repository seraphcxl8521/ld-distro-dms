package com.ld.dms.app.controller.distributor;

import com.ld.dms.common.page.PageResult;
import com.ld.dms.order.application.query.DistributorOrderDetailView;
import com.ld.dms.order.application.query.DistributorOrderItemListQuery;
import com.ld.dms.order.application.query.DistributorOrderListQuery;
import com.ld.dms.order.application.query.DistributorOrderQueryService;
import com.ld.dms.order.application.query.DistributorOrderSummaryView;
import com.ld.dms.order.application.query.OrderItemRowView;
import com.ld.dms.order.application.query.OrderItemView;
import com.ld.dms.order.application.query.ReverseOrderSummaryView;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DistributorOrderControllerTest {

    private DistributorOrderQueryService distributorOrderQueryService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DistributorControllerTestSupport.putTraceId();
        distributorOrderQueryService = mock(DistributorOrderQueryService.class);
        mockMvc = DistributorControllerTestSupport.mockMvc(
                new DistributorOrderController(distributorOrderQueryService));
    }

    @AfterEach
    void tearDown() {
        DistributorControllerTestSupport.clearTraceId();
    }

    @Test
    void listMyOrdersBindsCurrentDistributorAndQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        DistributorOrderSummaryView view = new DistributorOrderSummaryView(3001L, "ORD3001",
                "EXT3001", "MALL", 501L, false, 10000L, 500L, 9500L, 0L,
                OrderStatus.RECEIVED, false, now, now.plusDays(7), null, now);
        DistributorOrderListQuery expected = new DistributorOrderListQuery(OrderStatus.RECEIVED,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0), 2, 10);
        when(distributorOrderQueryService.listMyOrders(501L, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders")
                                .param("orderStatus", "RECEIVED")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("pageNo", "2")
                                .param("pageSize", "10"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.traceId").value(DistributorControllerTestSupport.TRACE_ID))
                        .andExpect(jsonPath("$.data.total").value(1))
                        .andExpect(jsonPath("$.data.pageNo").value(2))
                        .andExpect(jsonPath("$.data.items[0].orderNo").value("ORD3001"))
                        .andExpect(jsonPath("$.data.items[0].distributorId").value(501)));
        verify(distributorOrderQueryService).listMyOrders(501L, expected);
    }

    @Test
    void listMyOrdersUsesDefaultPageQueryWhenParamsAbsent() throws Exception {
        DistributorOrderListQuery expected = new DistributorOrderListQuery(null, null, null, 1, 20);
        when(distributorOrderQueryService.listMyOrders(501L, expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.pageNo").value(1))
                        .andExpect(jsonPath("$.data.pageSize").value(20)));
        verify(distributorOrderQueryService).listMyOrders(501L, expected);
    }

    @Test
    void listMyOrdersMapsTimeFieldSortByAndSortDir() throws Exception {
        DistributorOrderListQuery expected = new DistributorOrderListQuery(OrderStatus.PAID,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "paidAt", "totalPaidAmount", "ASC", 1, 20);
        when(distributorOrderQueryService.listMyOrders(501L, expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders")
                                .param("orderStatus", "PAID")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("timeField", "paidAt")
                                .param("sortBy", "totalPaidAmount")
                                .param("sortDir", "ASC"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0)));
        verify(distributorOrderQueryService).listMyOrders(501L, expected);
    }

    @Test
    void listMyOrderItemsBindsCurrentDistributorAndQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderItemRowView row = new OrderItemRowView(4001L, 3001L, "I1", "SKU1", "CAT1", "商品A",
                1, 10000L, 9500L, 0, 0L, "ORD3001", "EXT3001", "MALL", 501L,
                OrderStatus.SETTLED, now.minusDays(1), now.minusHours(12), now.minusHours(6),
                now.minusHours(1), now, now);
        DistributorOrderItemListQuery expected = new DistributorOrderItemListQuery(OrderStatus.SETTLED,
                "SKU1", "CAT1", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "settledAt", "commissionableAmount", "DESC", 2, 10);
        when(distributorOrderQueryService.listMyOrderItems(501L, expected))
                .thenReturn(new PageResult<>(List.of(row), 1L, 2, 10));

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders/items")
                                .param("orderStatus", "SETTLED")
                                .param("externalSkuId", "SKU1")
                                .param("externalCategoryId", "CAT1")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("timeField", "settledAt")
                                .param("sortBy", "commissionableAmount")
                                .param("sortDir", "DESC")
                                .param("pageNo", "2")
                                .param("pageSize", "10"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.total").value(1))
                        .andExpect(jsonPath("$.data.pageNo").value(2))
                        .andExpect(jsonPath("$.data.items[0].itemId").value(4001))
                        .andExpect(jsonPath("$.data.items[0].orderNo").value("ORD3001"))
                        .andExpect(jsonPath("$.data.items[0].distributorId").value(501)));
        verify(distributorOrderQueryService).listMyOrderItems(501L, expected);
    }

    @Test
    void listMyOrderItemsUsesDefaultPageQueryWhenParamsAbsent() throws Exception {
        DistributorOrderItemListQuery expected = new DistributorOrderItemListQuery(
                null, null, null, null, null, null, null, null, 1, 20);
        when(distributorOrderQueryService.listMyOrderItems(501L, expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders/items"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.pageNo").value(1))
                        .andExpect(jsonPath("$.data.pageSize").value(20)));
        verify(distributorOrderQueryService).listMyOrderItems(501L, expected);
    }

    @Test
    void getMyOrderDetailBindsCurrentDistributor() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        DistributorOrderSummaryView summary = new DistributorOrderSummaryView(3001L, "ORD3001",
                "EXT3001", "MALL", 501L, false, 10000L, 500L, 9500L, 0L,
                OrderStatus.SETTLED, false, now, now.plusDays(7), now.plusDays(8), now);
        OrderItemView item = new OrderItemView(4001L, 3001L, "I1", "SKU1", "CAT1", "商品A",
                1, 10000L, 9500L, 0, 0L, now);
        ReverseOrderSummaryView reverse = new ReverseOrderSummaryView(6001L, "REV6001", "EXTR6001",
                3001L, ReverseType.REFUND_ONLY, ReverseOrderStatus.REFUNDED, 1000L, false, now, now);
        DistributorOrderDetailView detail = new DistributorOrderDetailView(
                summary, List.of(item), List.of(reverse));
        when(distributorOrderQueryService.getMyOrderDetail(501L, 3001L)).thenReturn(detail);

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders/3001"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.order.orderNo").value("ORD3001"))
                        .andExpect(jsonPath("$.data.items[0].skuName").value("商品A"))
                        .andExpect(jsonPath("$.data.reverseOrders[0].reverseNo").value("REV6001")));
        verify(distributorOrderQueryService).getMyOrderDetail(501L, 3001L);
    }
}
