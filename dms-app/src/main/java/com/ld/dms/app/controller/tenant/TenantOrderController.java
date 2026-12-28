package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/tenant/v1")
public class TenantOrderController {

    private final TenantOrderQueryService tenantOrderQueryService;

    public TenantOrderController(TenantOrderQueryService tenantOrderQueryService) {
        this.tenantOrderQueryService = tenantOrderQueryService;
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
            @RequestParam(required = false) Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(tenantOrderQueryService.listOrders(
                new TenantOrderListQuery(orderNo, externalOrderNo, distributorId, orderStatus,
                        settlementHold, from, to, timeField, sortBy, sortDir, page.pageNo(), page.pageSize())));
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
            @RequestParam(required = false) Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(tenantOrderQueryService.listOrderItems(
                new TenantOrderItemListQuery(orderNo, externalOrderNo, distributorId, orderStatus,
                        settlementHold, externalSkuId, externalCategoryId, from, to, timeField, sortBy, sortDir,
                        page.pageNo(), page.pageSize())));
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
            @RequestParam(required = false) Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(tenantOrderQueryService.listReverseOrders(
                new TenantReverseOrderListQuery(reverseNo, externalReverseNo, orderId, status,
                        reverseType, from, to, timeField, sortBy, sortDir, page.pageNo(), page.pageSize())));
    }
}
