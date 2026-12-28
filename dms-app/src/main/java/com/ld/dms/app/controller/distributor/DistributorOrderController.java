package com.ld.dms.app.controller.distributor;

import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.export.ExportFormatters;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.application.query.DistributorOrderDetailView;
import com.ld.dms.order.application.query.DistributorOrderItemListQuery;
import com.ld.dms.order.application.query.DistributorOrderListQuery;
import com.ld.dms.order.application.query.DistributorOrderQueryService;
import com.ld.dms.order.application.query.DistributorOrderSummaryView;
import com.ld.dms.order.application.query.OrderItemRowView;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/distributor/v1/orders")
public class DistributorOrderController {

    private static final List<String> ORDER_HEADERS = List.of(
            "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "是否自购",
            "实付总额（元）", "运费（元）", "可分润金额（元）", "已退金额（元）", "订单状态", "结算挂起",
            "支付时间", "发货时间", "确认收货时间", "预计结算时间", "实际结算时间", "关闭时间", "创建时间");

    private static final List<String> ORDER_ITEM_HEADERS = List.of(
            "订单行ID", "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "订单状态",
            "外部订单行ID", "外部SKU ID", "外部类目ID", "SKU名称", "购买数量",
            "行实付金额（元）", "行分润基数（元）", "已退数量", "已退金额（元）",
            "支付时间", "发货时间", "确认收货时间", "实际结算时间", "关闭时间", "订单创建时间");

    private final DistributorOrderQueryService distributorOrderQueryService;
    private final CsvExportExecutor csvExportExecutor;

    public DistributorOrderController(DistributorOrderQueryService distributorOrderQueryService,
                                      CsvExportExecutor csvExportExecutor) {
        this.distributorOrderQueryService = distributorOrderQueryService;
        this.csvExportExecutor = csvExportExecutor;
    }

    @GetMapping
    public ApiResponse<PageResult<DistributorOrderSummaryView>> listMyOrders(
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return DistributorControllerSupport.success(distributorOrderQueryService.listMyOrders(
                distributorId, new DistributorOrderListQuery(orderStatus, from, to,
                        timeField, sortBy, sortDir, page.pageNo(), page.pageSize())));
    }

    @GetMapping("/export")
    public void exportMyOrders(
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        DistributorOrderListQuery query = new DistributorOrderListQuery(orderStatus, from, to,
                timeField, sortBy, sortDir, 1, 1);
        ExportRequestContext ctx = new ExportRequestContext(
                TenantContext.requireTenantId(), ExportChannel.DISTRIBUTOR, distributorId,
                "ORDER", "my-orders",
                filterSummary("orderStatus", orderStatus, "timeField", timeField,
                        "from", from, "to", to, "sortBy", sortBy, "sortDir", sortDir),
                from, to);
        csvExportExecutor.export(ctx,
                () -> distributorOrderQueryService.countMyOrders(distributorId, query),
                (pageNo, batchSize) -> distributorOrderQueryService.listMyOrdersBatch(
                        distributorId, query, pageNo, batchSize),
                ORDER_HEADERS,
                DistributorOrderController::toOrderRow,
                response);
    }

    @GetMapping("/items")
    public ApiResponse<PageResult<OrderItemRowView>> listMyOrderItems(
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) String externalSkuId,
            @RequestParam(required = false) String externalCategoryId,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return DistributorControllerSupport.success(distributorOrderQueryService.listMyOrderItems(
                distributorId, new DistributorOrderItemListQuery(orderStatus, externalSkuId, externalCategoryId,
                        from, to, timeField, sortBy, sortDir, page.pageNo(), page.pageSize())));
    }

    @GetMapping("/items/export")
    public void exportMyOrderItems(
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) String externalSkuId,
            @RequestParam(required = false) String externalCategoryId,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        DistributorOrderItemListQuery query = new DistributorOrderItemListQuery(orderStatus, externalSkuId,
                externalCategoryId, from, to, timeField, sortBy, sortDir, 1, 1);
        ExportRequestContext ctx = new ExportRequestContext(
                TenantContext.requireTenantId(), ExportChannel.DISTRIBUTOR, distributorId,
                "ORDER_ITEM", "my-order-items",
                filterSummary("orderStatus", orderStatus, "externalSkuId", externalSkuId,
                        "externalCategoryId", externalCategoryId, "timeField", timeField,
                        "from", from, "to", to, "sortBy", sortBy, "sortDir", sortDir),
                from, to);
        csvExportExecutor.export(ctx,
                () -> distributorOrderQueryService.countMyOrderItems(distributorId, query),
                (pageNo, batchSize) -> distributorOrderQueryService.listMyOrderItemsBatch(
                        distributorId, query, pageNo, batchSize),
                ORDER_ITEM_HEADERS,
                DistributorOrderController::toOrderItemRow,
                response);
    }

    @GetMapping("/{orderId}")
    public ApiResponse<DistributorOrderDetailView> getMyOrderDetail(@PathVariable long orderId) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return DistributorControllerSupport.success(
                distributorOrderQueryService.getMyOrderDetail(distributorId, orderId));
    }

    private static List<CsvCell> toOrderRow(DistributorOrderSummaryView view) {
        return List.of(
                text(view.orderId()),
                text(view.orderNo()),
                text(view.externalOrderNo()),
                text(view.channelCode()),
                text(view.distributorId()),
                text(view.isSelfPurchase()),
                CsvCell.number(ExportFormatters.formatYuan(view.totalPaidAmount())),
                CsvCell.number(ExportFormatters.formatYuan(view.freightAmount())),
                CsvCell.number(ExportFormatters.formatYuan(view.commissionableAmount())),
                CsvCell.number(ExportFormatters.formatYuan(view.refundedAmount())),
                text(view.orderStatus()),
                text(view.settlementHold()),
                CsvCell.text(ExportFormatters.formatDateTime(view.paidAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.shippedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.receivedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.expectedSettleAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.settledAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.closedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.createdAt())));
    }

    private static List<CsvCell> toOrderItemRow(OrderItemRowView view) {
        return List.of(
                text(view.itemId()),
                text(view.orderId()),
                text(view.orderNo()),
                text(view.externalOrderNo()),
                text(view.channelCode()),
                text(view.distributorId()),
                text(view.orderStatus()),
                text(view.externalItemId()),
                text(view.externalSkuId()),
                text(view.externalCategoryId()),
                text(view.skuName()),
                CsvCell.number(String.valueOf(view.quantity())),
                CsvCell.number(ExportFormatters.formatYuan(view.paidAmount())),
                CsvCell.number(ExportFormatters.formatYuan(view.commissionableAmount())),
                CsvCell.number(String.valueOf(view.refundedQuantity())),
                CsvCell.number(ExportFormatters.formatYuan(view.refundedAmount())),
                CsvCell.text(ExportFormatters.formatDateTime(view.paidAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.shippedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.receivedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.settledAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.closedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.orderCreatedAt())));
    }

    private static CsvCell text(Object value) {
        return CsvCell.text(value == null ? "" : String.valueOf(value));
    }

    private static String filterSummary(Object... pairs) {
        StringBuilder summary = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            if (value == null || (value instanceof String s && s.isBlank())) {
                continue;
            }
            if (!summary.isEmpty()) {
                summary.append(';');
            }
            summary.append(pairs[i]).append('=').append(value);
        }
        return summary.toString();
    }
}
