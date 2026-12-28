package com.ld.dms.app.controller.distributor;

import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DistributorOrderControllerTest {

    private static final long TENANT_ID = 1001L;

    private DistributorOrderQueryService distributorOrderQueryService;
    private CsvExportExecutor csvExportExecutor;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DistributorControllerTestSupport.putTraceId();
        TenantContext.setTenantId(TENANT_ID);
        distributorOrderQueryService = mock(DistributorOrderQueryService.class);
        csvExportExecutor = mock(CsvExportExecutor.class);
        mockMvc = DistributorControllerTestSupport.mockMvc(
                new DistributorOrderController(distributorOrderQueryService, csvExportExecutor));
    }

    @AfterEach
    void tearDown() {
        DistributorControllerTestSupport.clearTraceId();
        TenantContext.clear();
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
    void exportMyOrdersBindsCurrentDistributorAndStreamsOrderColumns() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        DistributorOrderSummaryView view = new DistributorOrderSummaryView(3001L, "ORD3001",
                "EXT3001", "MALL", 501L, false, 10000L, 500L, 9500L, 0L,
                OrderStatus.RECEIVED, false, createdAt, createdAt.plusHours(1), createdAt.plusHours(2),
                createdAt.plusDays(7), null, null, createdAt);
        DistributorOrderListQuery expected = new DistributorOrderListQuery(OrderStatus.RECEIVED,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "paidAt", "totalPaidAmount", "ASC", 1, 1);
        when(distributorOrderQueryService.countMyOrders(501L, expected)).thenReturn(1L);
        when(distributorOrderQueryService.listMyOrdersBatch(501L, expected, 1, 1000))
                .thenReturn(List.of(view));
        AtomicReference<ExportInvocation<DistributorOrderSummaryView>> captured = captureExport();

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders/export")
                                .param("orderStatus", "RECEIVED")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("timeField", "paidAt")
                                .param("sortBy", "totalPaidAmount")
                                .param("sortDir", "ASC"))
                        .andExpect(status().isOk()));

        ExportInvocation<DistributorOrderSummaryView> invocation = captured.get();
        assertThat(invocation).isNotNull();
        ExportRequestContext ctx = invocation.ctx();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.DISTRIBUTOR);
        assertThat(ctx.operatorId()).isEqualTo(501L);
        assertThat(ctx.documentType()).isEqualTo("ORDER");
        assertThat(ctx.fileNamePrefix()).isEqualTo("my-orders");
        assertThat(ctx.filterSummary()).contains("orderStatus=RECEIVED").doesNotContain("BUYER");
        assertThat(invocation.countSupplier().getAsLong()).isEqualTo(1L);
        assertThat(invocation.batchFetcher().apply(1, 1000)).containsExactly(view);
        verify(distributorOrderQueryService).countMyOrders(501L, expected);
        verify(distributorOrderQueryService).listMyOrdersBatch(501L, expected, 1, 1000);

        assertThat(invocation.headers()).containsExactly(
                "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "是否自购",
                "实付总额（元）", "运费（元）", "可分润金额（元）", "已退金额（元）", "订单状态", "结算挂起",
                "支付时间", "发货时间", "确认收货时间", "预计结算时间", "实际结算时间", "关闭时间", "创建时间");
        List<CsvCell> row = invocation.rowMapper().apply(view);
        assertThat(row).hasSize(19);
        assertThat(row.get(0)).isEqualTo(CsvCell.text("3001"));
        assertThat(row.get(4)).isEqualTo(CsvCell.text("501"));
        assertThat(row.get(6)).isEqualTo(CsvCell.number("100.00"));
        assertThat(row.get(12)).isEqualTo(CsvCell.text("2026-01-01 10:00:00"));
        assertThat(row.get(18)).isEqualTo(CsvCell.text("2026-01-01 10:00:00"));
    }

    @Test
    void exportMyOrderItemsBindsCurrentDistributorAndStreamsItemColumns() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderItemRowView view = new OrderItemRowView(4001L, 3001L, "I1", "SKU1", "CAT1", "商品A",
                1, 10000L, 9500L, 0, 0L, "ORD3001", "EXT3001", "MALL", 501L,
                OrderStatus.SETTLED, now, now.plusHours(1), now.plusHours(2),
                now.plusHours(3), now.plusHours(4), now.minusDays(1));
        DistributorOrderItemListQuery expected = new DistributorOrderItemListQuery(OrderStatus.SETTLED,
                "SKU1", "CAT1", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "settledAt", "commissionableAmount", "DESC", 1, 1);
        when(distributorOrderQueryService.countMyOrderItems(501L, expected)).thenReturn(1L);
        when(distributorOrderQueryService.listMyOrderItemsBatch(501L, expected, 1, 1000))
                .thenReturn(List.of(view));
        AtomicReference<ExportInvocation<OrderItemRowView>> captured = captureExport();

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/orders/items/export")
                                .param("orderStatus", "SETTLED")
                                .param("externalSkuId", "SKU1")
                                .param("externalCategoryId", "CAT1")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("timeField", "settledAt")
                                .param("sortBy", "commissionableAmount")
                                .param("sortDir", "DESC"))
                        .andExpect(status().isOk()));

        ExportInvocation<OrderItemRowView> invocation = captured.get();
        assertThat(invocation).isNotNull();
        ExportRequestContext ctx = invocation.ctx();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.DISTRIBUTOR);
        assertThat(ctx.operatorId()).isEqualTo(501L);
        assertThat(ctx.documentType()).isEqualTo("ORDER_ITEM");
        assertThat(ctx.fileNamePrefix()).isEqualTo("my-order-items");
        assertThat(invocation.countSupplier().getAsLong()).isEqualTo(1L);
        assertThat(invocation.batchFetcher().apply(1, 1000)).containsExactly(view);
        verify(distributorOrderQueryService).countMyOrderItems(501L, expected);
        verify(distributorOrderQueryService).listMyOrderItemsBatch(501L, expected, 1, 1000);

        assertThat(invocation.headers()).containsExactly(
                "订单行ID", "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "订单状态",
                "外部订单行ID", "外部SKU ID", "外部类目ID", "SKU名称", "购买数量",
                "行实付金额（元）", "行分润基数（元）", "已退数量", "已退金额（元）",
                "支付时间", "发货时间", "确认收货时间", "实际结算时间", "关闭时间", "订单创建时间");
        List<CsvCell> row = invocation.rowMapper().apply(view);
        assertThat(row).hasSize(22);
        assertThat(row.get(0)).isEqualTo(CsvCell.text("4001"));
        assertThat(row.get(5)).isEqualTo(CsvCell.text("501"));
        assertThat(row.get(11)).isEqualTo(CsvCell.number("1"));
        assertThat(row.get(12)).isEqualTo(CsvCell.number("100.00"));
        assertThat(row.get(13)).isEqualTo(CsvCell.number("95.00"));
        assertThat(row.get(15)).isEqualTo(CsvCell.number("0.00"));
        assertThat(row.get(16)).isEqualTo(CsvCell.text("2026-01-01 10:00:00"));
        assertThat(row.get(20)).isEqualTo(CsvCell.text("2026-01-01 14:00:00"));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private <T> AtomicReference<ExportInvocation<T>> captureExport() {
        AtomicReference<ExportInvocation<T>> captured = new AtomicReference<>();
        doAnswer(invocation -> {
            captured.set(new ExportInvocation<>(
                    invocation.getArgument(0),
                    invocation.getArgument(1),
                    invocation.getArgument(2),
                    invocation.getArgument(3),
                    invocation.getArgument(4)));
            return null;
        }).when(csvExportExecutor).export(any(), any(), any(), anyList(), any(), any());
        return captured;
    }

    private record ExportInvocation<T>(ExportRequestContext ctx,
                                       LongSupplier countSupplier,
                                       BiFunction<Integer, Integer, List<T>> batchFetcher,
                                       List<String> headers,
                                       Function<T, List<CsvCell>> rowMapper) {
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
