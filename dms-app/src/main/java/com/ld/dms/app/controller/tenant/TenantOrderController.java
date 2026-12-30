package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.export.ExportFormatters;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.application.query.OrderDetailView;
import com.ld.dms.order.application.query.OrderItemRowView;
import com.ld.dms.order.application.query.OrderSummaryView;
import com.ld.dms.order.application.query.ReverseOrderSummaryView;
import com.ld.dms.order.application.query.TenantOrderItemListQuery;
import com.ld.dms.order.application.query.TenantOrderListQuery;
import com.ld.dms.order.application.query.TenantOrderQueryService;
import com.ld.dms.order.application.query.TenantReverseOrderListQuery;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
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
@RequestMapping("/api/tenant/v1")
public class TenantOrderController {

    private static final List<String> ORDER_HEADERS = List.of(
            "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "是否自购",
            "实付总额（元）", "运费（元）", "可分润金额（元）", "已退金额（元）", "订单状态", "结算挂起",
            "支付时间", "发货时间", "确认收货时间", "预计结算时间", "实际结算时间", "关闭时间", "创建时间");

    private static final List<String> ORDER_ITEM_HEADERS = List.of(
            "订单行ID", "订单ID", "系统订单号", "外部订单号", "渠道编码", "归因分销商ID", "订单状态",
            "外部订单行ID", "外部SKU ID", "外部类目ID", "SKU名称", "购买数量",
            "行实付金额（元）", "行分润基数（元）", "已退数量", "已退金额（元）",
            "支付时间", "发货时间", "确认收货时间", "实际结算时间", "关闭时间", "订单创建时间");

    private static final List<String> REVERSE_ORDER_HEADERS = List.of(
            "逆向单ID", "系统逆向单号", "外部售后单号", "关联订单ID", "逆向类型", "状态", "退款金额（元）",
            "是否含行明细", "售后申请时间", "退款完成时间", "关闭时间", "创建时间");

    private final TenantOrderQueryService tenantOrderQueryService;
    private final CsvExportExecutor csvExportExecutor;

    public TenantOrderController(TenantOrderQueryService tenantOrderQueryService,
                                 CsvExportExecutor csvExportExecutor) {
        this.tenantOrderQueryService = tenantOrderQueryService;
        this.csvExportExecutor = csvExportExecutor;
    }

    @SaCheckPermission(value = "order:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/orders")
    public ApiResponse<PageResult<OrderSummaryView>> listOrders(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) String externalOrderNo,
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) Boolean settlementHold,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        TenantOrderListQuery query = new TenantOrderListQuery(orderNo, externalOrderNo, distributorId, orderStatus,
                settlementHold, from, to, timeField, sortBy, sortDir, page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? tenantOrderQueryService.listOrders(query, false)
                : tenantOrderQueryService.listOrders(query));
    }

    @SaCheckPermission(value = {"order:read", "export:execute"}, mode = SaMode.AND, type = IamStpKit.TYPE_TENANT)
    @GetMapping("/orders/export")
    public void exportOrders(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) String externalOrderNo,
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) Boolean settlementHold,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        TenantOrderListQuery query = new TenantOrderListQuery(orderNo, externalOrderNo, distributorId, orderStatus,
                settlementHold, from, to, timeField, sortBy, sortDir, 1, 1);
        ExportRequestContext ctx = new ExportRequestContext(
                TenantContext.requireTenantId(), ExportChannel.TENANT, IamStpKit.TENANT.getLoginIdAsLong(),
                "ORDER", "distribution-orders",
                filterSummary("orderNo", orderNo, "externalOrderNo", externalOrderNo, "distributorId", distributorId,
                        "orderStatus", orderStatus, "settlementHold", settlementHold,
                        "timeField", timeField, "from", from, "to", to, "sortBy", sortBy, "sortDir", sortDir),
                from, to);
        csvExportExecutor.export(ctx,
                () -> tenantOrderQueryService.countOrders(query),
                (pageNo, batchSize) -> tenantOrderQueryService.listOrdersBatch(query, pageNo, batchSize),
                ORDER_HEADERS,
                TenantOrderController::toOrderRow,
                response);
    }

    @SaCheckPermission(value = "order:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/orders/items")
    public ApiResponse<PageResult<OrderItemRowView>> listOrderItems(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) String externalOrderNo,
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) Boolean settlementHold,
            @RequestParam(required = false) String externalSkuId,
            @RequestParam(required = false) String externalCategoryId,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        TenantOrderItemListQuery query = new TenantOrderItemListQuery(orderNo, externalOrderNo, distributorId,
                orderStatus, settlementHold, externalSkuId, externalCategoryId, from, to, timeField, sortBy, sortDir,
                page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? tenantOrderQueryService.listOrderItems(query, false)
                : tenantOrderQueryService.listOrderItems(query));
    }

    @SaCheckPermission(value = {"order:read", "export:execute"}, mode = SaMode.AND, type = IamStpKit.TYPE_TENANT)
    @GetMapping("/orders/items/export")
    public void exportOrderItems(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) String externalOrderNo,
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) OrderStatus orderStatus,
            @RequestParam(required = false) Boolean settlementHold,
            @RequestParam(required = false) String externalSkuId,
            @RequestParam(required = false) String externalCategoryId,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        TenantOrderItemListQuery query = new TenantOrderItemListQuery(orderNo, externalOrderNo, distributorId,
                orderStatus, settlementHold, externalSkuId, externalCategoryId, from, to, timeField, sortBy, sortDir,
                1, 1);
        ExportRequestContext ctx = new ExportRequestContext(
                TenantContext.requireTenantId(), ExportChannel.TENANT, IamStpKit.TENANT.getLoginIdAsLong(),
                "ORDER_ITEM", "order-items",
                filterSummary("orderNo", orderNo, "externalOrderNo", externalOrderNo, "distributorId", distributorId,
                        "orderStatus", orderStatus, "settlementHold", settlementHold,
                        "externalSkuId", externalSkuId, "externalCategoryId", externalCategoryId,
                        "timeField", timeField, "from", from, "to", to, "sortBy", sortBy, "sortDir", sortDir),
                from, to);
        csvExportExecutor.export(ctx,
                () -> tenantOrderQueryService.countOrderItems(query),
                (pageNo, batchSize) -> tenantOrderQueryService.listOrderItemsBatch(query, pageNo, batchSize),
                ORDER_ITEM_HEADERS,
                TenantOrderController::toOrderItemRow,
                response);
    }

    @SaCheckPermission(value = "order:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/reverse-orders/{reverseOrderId}")
    public ApiResponse<ReverseOrderSummaryView> getReverseOrder(@PathVariable long reverseOrderId) {
        return TenantControllerSupport.success(tenantOrderQueryService.getReverseOrder(reverseOrderId));
    }

    @SaCheckPermission(value = "order:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/orders/items/{itemId}")
    public ApiResponse<OrderItemRowView> getOrderItem(@PathVariable long itemId) {
        return TenantControllerSupport.success(tenantOrderQueryService.getOrderItem(itemId));
    }

    @SaCheckPermission(value = "order:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/orders/{orderId}")
    public ApiResponse<OrderDetailView> getOrderDetail(@PathVariable long orderId) {
        return TenantControllerSupport.success(tenantOrderQueryService.getOrderDetail(orderId));
    }

    @SaCheckPermission(value = "order:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/reverse-orders")
    public ApiResponse<PageResult<ReverseOrderSummaryView>> listReverseOrders(
            @RequestParam(required = false) String reverseNo,
            @RequestParam(required = false) String externalReverseNo,
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) ReverseOrderStatus status,
            @RequestParam(required = false) ReverseType reverseType,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        TenantReverseOrderListQuery query = new TenantReverseOrderListQuery(reverseNo, externalReverseNo, orderId,
                status, reverseType, from, to, timeField, sortBy, sortDir, page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? tenantOrderQueryService.listReverseOrders(query, false)
                : tenantOrderQueryService.listReverseOrders(query));
    }

    @SaCheckPermission(value = {"order:read", "export:execute"}, mode = SaMode.AND, type = IamStpKit.TYPE_TENANT)
    @GetMapping("/reverse-orders/export")
    public void exportReverseOrders(
            @RequestParam(required = false) String reverseNo,
            @RequestParam(required = false) String externalReverseNo,
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) ReverseOrderStatus status,
            @RequestParam(required = false) ReverseType reverseType,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        TenantReverseOrderListQuery query = new TenantReverseOrderListQuery(reverseNo, externalReverseNo, orderId,
                status, reverseType, from, to, timeField, sortBy, sortDir, 1, 1);
        ExportRequestContext ctx = new ExportRequestContext(
                TenantContext.requireTenantId(), ExportChannel.TENANT, IamStpKit.TENANT.getLoginIdAsLong(),
                "REVERSE_ORDER", "reverse-orders",
                filterSummary("reverseNo", reverseNo, "externalReverseNo", externalReverseNo, "orderId", orderId,
                        "status", status, "reverseType", reverseType,
                        "timeField", timeField, "from", from, "to", to, "sortBy", sortBy, "sortDir", sortDir),
                from, to);
        csvExportExecutor.export(ctx,
                () -> tenantOrderQueryService.countReverseOrders(query),
                (pageNo, batchSize) -> tenantOrderQueryService.listReverseOrdersBatch(query, pageNo, batchSize),
                REVERSE_ORDER_HEADERS,
                TenantOrderController::toReverseOrderRow,
                response);
    }

    private static List<CsvCell> toOrderRow(OrderSummaryView view) {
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

    private static List<CsvCell> toReverseOrderRow(ReverseOrderSummaryView view) {
        return List.of(
                text(view.reverseOrderId()),
                text(view.reverseNo()),
                text(view.externalReverseNo()),
                text(view.orderId()),
                text(view.reverseType()),
                text(view.status()),
                CsvCell.number(ExportFormatters.formatYuan(view.refundAmount())),
                text(view.hasItemDetail()),
                CsvCell.text(ExportFormatters.formatDateTime(view.appliedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.refundedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.closedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(view.createdAt())));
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
