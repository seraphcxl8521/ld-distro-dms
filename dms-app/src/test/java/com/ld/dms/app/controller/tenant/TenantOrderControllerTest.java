package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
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
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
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

class TenantOrderControllerTest {

    private static final long TENANT_ID = 1001L;
    private static final long OPERATOR_ID = 88L;

    private TenantOrderQueryService tenantOrderQueryService;
    private CsvExportExecutor csvExportExecutor;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        TenantContext.setTenantId(TENANT_ID);
        tenantOrderQueryService = mock(TenantOrderQueryService.class);
        csvExportExecutor = mock(CsvExportExecutor.class);
        mockMvc = TenantControllerTestSupport.mockMvc(
                new TenantOrderController(tenantOrderQueryService, csvExportExecutor));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
        TenantContext.clear();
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
    void getReverseOrderReturnsSummaryView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ReverseOrderSummaryView view = new ReverseOrderSummaryView(6001L, "REV6001", "EXTR6001",
                3001L, 2001L, ReverseType.RETURN_REFUND, ReverseOrderStatus.REFUNDED, 2000L, true,
                now, now, now, now);
        when(tenantOrderQueryService.getReverseOrder(6001L)).thenReturn(view);

        mockMvc.perform(get("/api/tenant/v1/reverse-orders/6001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.reverseOrderId").value(6001))
                .andExpect(jsonPath("$.data.orderId").value(3001))
                .andExpect(jsonPath("$.data.distributorId").value(2001))
                .andExpect(jsonPath("$.data.status").value("REFUNDED"));
        verify(tenantOrderQueryService).getReverseOrder(6001L);
    }

    @Test
    void getOrderItemReturnsRowView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderItemRowView view = new OrderItemRowView(4001L, 3001L, "I1", "SKU1", "CAT1", "商品A",
                2, 10000L, 9500L, 0, 0L, "ORD3001", "EXT3001", "MALL", 2001L,
                OrderStatus.RECEIVED, now, now, now, null, null, now);
        when(tenantOrderQueryService.getOrderItem(4001L)).thenReturn(view);

        mockMvc.perform(get("/api/tenant/v1/orders/items/4001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.itemId").value(4001))
                .andExpect(jsonPath("$.data.orderId").value(3001))
                .andExpect(jsonPath("$.data.skuName").value("商品A"));
        verify(tenantOrderQueryService).getOrderItem(4001L);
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
    void exportOrdersStreamsOrderColumnsAndRequiresTenantAndExportPermissions() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderSummaryView view = new OrderSummaryView(3001L, "ORD3001", "EXT3001", "MALL", 2001L,
                "BUYER_SECRET_ID", false, 10000L, 500L, 9500L, 200L, OrderStatus.SETTLED, false,
                createdAt, createdAt.plusHours(1), createdAt.plusHours(2), createdAt.plusDays(7),
                createdAt.plusDays(8), createdAt.plusDays(9), createdAt);
        TenantOrderListQuery expected = new TenantOrderListQuery("ORD3001", "EXT3001", 2001L,
                OrderStatus.SETTLED, false, LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 2, 0, 0), "paidAt", "totalPaidAmount", "ASC", 1, 1);
        when(tenantOrderQueryService.countOrders(expected)).thenReturn(1L);
        when(tenantOrderQueryService.listOrdersBatch(expected, 1, 1000)).thenReturn(List.of(view));
        AtomicReference<ExportInvocation<OrderSummaryView>> captured = captureExport();

        TenantControllerTestSupport.withLogin(OPERATOR_ID, () ->
                mockMvc.perform(get("/api/tenant/v1/orders/export")
                                .param("orderNo", "ORD3001")
                                .param("externalOrderNo", "EXT3001")
                                .param("distributorId", "2001")
                                .param("orderStatus", "SETTLED")
                                .param("settlementHold", "false")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("timeField", "paidAt")
                                .param("sortBy", "totalPaidAmount")
                                .param("sortDir", "ASC"))
                        .andExpect(status().isOk()));

        ExportInvocation<OrderSummaryView> invocation = captured.get();
        assertThat(invocation).isNotNull();
        ExportRequestContext ctx = invocation.ctx();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.TENANT);
        assertThat(ctx.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(ctx.documentType()).isEqualTo("ORDER");
        assertThat(ctx.fileNamePrefix()).isEqualTo("distribution-orders");
        assertThat(ctx.filterSummary()).contains("orderStatus=SETTLED").doesNotContain("BUYER_SECRET_ID");
        assertThat(ctx.from()).isEqualTo(LocalDateTime.of(2026, 1, 1, 0, 0));
        assertThat(ctx.to()).isEqualTo(LocalDateTime.of(2026, 1, 2, 0, 0));

        assertThat(invocation.countSupplier().getAsLong()).isEqualTo(1L);
        assertThat(invocation.batchFetcher().apply(1, 1000)).containsExactly(view);
        verify(tenantOrderQueryService).countOrders(expected);
        verify(tenantOrderQueryService).listOrdersBatch(expected, 1, 1000);

        assertThat(invocation.headers()).containsExactly(
                "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "是否自购",
                "实付总额（元）", "运费（元）", "可分润金额（元）", "已退金额（元）", "订单状态", "结算挂起",
                "支付时间", "发货时间", "确认收货时间", "预计结算时间", "实际结算时间", "关闭时间", "创建时间");
        List<CsvCell> row = invocation.rowMapper().apply(view);
        assertThat(row).hasSize(19);
        assertThat(row.get(0)).isEqualTo(CsvCell.text("3001"));
        assertThat(row.get(1)).isEqualTo(CsvCell.text("ORD3001"));
        assertThat(row.get(4)).isEqualTo(CsvCell.text("2001"));
        assertThat(row.get(5)).isEqualTo(CsvCell.text("false"));
        assertThat(row.get(6)).isEqualTo(CsvCell.number("100.00"));
        assertThat(row.get(7)).isEqualTo(CsvCell.number("5.00"));
        assertThat(row.get(8)).isEqualTo(CsvCell.number("95.00"));
        assertThat(row.get(9)).isEqualTo(CsvCell.number("2.00"));
        assertThat(row.get(10)).isEqualTo(CsvCell.text("SETTLED"));
        assertThat(row.get(12)).isEqualTo(CsvCell.text("2026-01-01 10:00:00"));
        assertThat(row.get(15)).isEqualTo(CsvCell.text("2026-01-08 10:00:00"));
        assertThat(row.get(18)).isEqualTo(CsvCell.text("2026-01-01 10:00:00"));
        assertThat(row).noneMatch(cell -> cell.value() != null && cell.value().contains("BUYER_SECRET_ID"));
    }

    @Test
    void exportOrderItemsStreamsOrderItemColumns() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        OrderItemRowView view = new OrderItemRowView(4001L, 3001L, "I1", "SKU1", "CAT1", "商品A",
                2, 5000L, 4000L, 1, 500L, "ORD3001", "EXT3001", "MALL", 2001L,
                OrderStatus.PAID, now, now.plusHours(1), now.plusHours(2),
                now.plusHours(3), now.plusHours(4), now.minusDays(1));
        TenantOrderItemListQuery expected = new TenantOrderItemListQuery("ORD3001", "EXT3001", 2001L,
                OrderStatus.PAID, false, "SKU1", "CAT1",
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "paidAt", "paidAmount", "ASC", 1, 1);
        when(tenantOrderQueryService.countOrderItems(expected)).thenReturn(1L);
        when(tenantOrderQueryService.listOrderItemsBatch(expected, 1, 1000)).thenReturn(List.of(view));
        AtomicReference<ExportInvocation<OrderItemRowView>> captured = captureExport();

        TenantControllerTestSupport.withLogin(OPERATOR_ID, () ->
                mockMvc.perform(get("/api/tenant/v1/orders/items/export")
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
                                .param("sortDir", "ASC"))
                        .andExpect(status().isOk()));

        ExportInvocation<OrderItemRowView> invocation = captured.get();
        assertThat(invocation).isNotNull();
        assertThat(invocation.ctx().documentType()).isEqualTo("ORDER_ITEM");
        assertThat(invocation.ctx().fileNamePrefix()).isEqualTo("order-items");
        assertThat(invocation.ctx().channel()).isEqualTo(ExportChannel.TENANT);
        assertThat(invocation.countSupplier().getAsLong()).isEqualTo(1L);
        assertThat(invocation.batchFetcher().apply(1, 1000)).containsExactly(view);
        verify(tenantOrderQueryService).countOrderItems(expected);
        verify(tenantOrderQueryService).listOrderItemsBatch(expected, 1, 1000);

        assertThat(invocation.headers()).containsExactly(
                "订单行ID", "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "订单状态",
                "外部订单行ID", "外部SKU ID", "外部类目ID", "SKU名称", "购买数量",
                "行实付金额（元）", "行分润基数（元）", "已退数量", "已退金额（元）",
                "支付时间", "发货时间", "确认收货时间", "实际结算时间", "关闭时间", "订单创建时间");
        List<CsvCell> row = invocation.rowMapper().apply(view);
        assertThat(row).hasSize(22);
        assertThat(row.get(0)).isEqualTo(CsvCell.text("4001"));
        assertThat(row.get(10)).isEqualTo(CsvCell.text("商品A"));
        assertThat(row.get(11)).isEqualTo(CsvCell.number("2"));
        assertThat(row.get(12)).isEqualTo(CsvCell.number("50.00"));
        assertThat(row.get(13)).isEqualTo(CsvCell.number("40.00"));
        assertThat(row.get(14)).isEqualTo(CsvCell.number("1"));
        assertThat(row.get(15)).isEqualTo(CsvCell.number("5.00"));
        assertThat(row.get(16)).isEqualTo(CsvCell.text("2026-01-01 10:00:00"));
        assertThat(row.get(21)).isEqualTo(CsvCell.text("2025-12-31 10:00:00"));
    }

    @Test
    void exportReverseOrdersStreamsReverseColumns() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ReverseOrderSummaryView view = new ReverseOrderSummaryView(6001L, "REV6001", "EXTR6001",
                3001L, ReverseType.RETURN_REFUND, ReverseOrderStatus.REFUNDED, 1000L, true,
                now, now.plusHours(1), now.plusHours(2), now.plusHours(3));
        TenantReverseOrderListQuery expected = new TenantReverseOrderListQuery("REV6001", "EXTR6001",
                3001L, ReverseOrderStatus.REFUNDED, ReverseType.RETURN_REFUND,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "appliedAt", "refundAmount", "DESC", 1, 1);
        when(tenantOrderQueryService.countReverseOrders(expected)).thenReturn(1L);
        when(tenantOrderQueryService.listReverseOrdersBatch(expected, 1, 1000)).thenReturn(List.of(view));
        AtomicReference<ExportInvocation<ReverseOrderSummaryView>> captured = captureExport();

        TenantControllerTestSupport.withLogin(OPERATOR_ID, () ->
                mockMvc.perform(get("/api/tenant/v1/reverse-orders/export")
                                .param("reverseNo", "REV6001")
                                .param("externalReverseNo", "EXTR6001")
                                .param("orderId", "3001")
                                .param("status", "REFUNDED")
                                .param("reverseType", "RETURN_REFUND")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("timeField", "appliedAt")
                                .param("sortBy", "refundAmount")
                                .param("sortDir", "DESC"))
                        .andExpect(status().isOk()));

        ExportInvocation<ReverseOrderSummaryView> invocation = captured.get();
        assertThat(invocation).isNotNull();
        assertThat(invocation.ctx().documentType()).isEqualTo("REVERSE_ORDER");
        assertThat(invocation.ctx().fileNamePrefix()).isEqualTo("reverse-orders");
        assertThat(invocation.countSupplier().getAsLong()).isEqualTo(1L);
        assertThat(invocation.batchFetcher().apply(1, 1000)).containsExactly(view);
        verify(tenantOrderQueryService).countReverseOrders(expected);
        verify(tenantOrderQueryService).listReverseOrdersBatch(expected, 1, 1000);

        assertThat(invocation.headers()).containsExactly(
                "逆向单ID", "系统逆向单号", "外部售后单号", "关联订单ID", "逆向类型", "状态", "退款金额（元）",
                "是否含行明细", "售后申请时间", "退款完成时间", "关闭时间", "创建时间");
        List<CsvCell> row = invocation.rowMapper().apply(view);
        assertThat(row).hasSize(12);
        assertThat(row.get(0)).isEqualTo(CsvCell.text("6001"));
        assertThat(row.get(4)).isEqualTo(CsvCell.text("RETURN_REFUND"));
        assertThat(row.get(5)).isEqualTo(CsvCell.text("REFUNDED"));
        assertThat(row.get(6)).isEqualTo(CsvCell.number("10.00"));
        assertThat(row.get(7)).isEqualTo(CsvCell.text("true"));
        assertThat(row.get(8)).isEqualTo(CsvCell.text("2026-01-01 10:00:00"));
        assertThat(row.get(11)).isEqualTo(CsvCell.text("2026-01-01 13:00:00"));
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() throws Exception {
        assertPermission("listOrders", "order:read");
        assertPermission("exportOrders", "order:read", "export:execute");
        assertPermission("listOrderItems", "order:read");
        assertPermission("exportOrderItems", "order:read", "export:execute");
        assertPermission("getReverseOrder", "order:read");
        assertPermission("getOrderItem", "order:read");
        assertPermission("getOrderDetail", "order:read");
        assertPermission("listReverseOrders", "order:read");
        assertPermission("exportReverseOrders", "order:read", "export:execute");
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

    private static void assertPermission(String methodName, String... permissions) throws Exception {
        Method method = java.util.Arrays.stream(TenantOrderController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permissions);
        assertThat(annotation.mode()).isEqualTo(SaMode.AND);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
