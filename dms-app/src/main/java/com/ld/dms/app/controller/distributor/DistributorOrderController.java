package com.ld.dms.app.controller.distributor;

import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.order.application.query.DistributorOrderDetailView;
import com.ld.dms.order.application.query.DistributorOrderItemListQuery;
import com.ld.dms.order.application.query.DistributorOrderListQuery;
import com.ld.dms.order.application.query.DistributorOrderQueryService;
import com.ld.dms.order.application.query.DistributorOrderSummaryView;
import com.ld.dms.order.application.query.OrderItemRowView;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/distributor/v1/orders")
public class DistributorOrderController {

    private final DistributorOrderQueryService distributorOrderQueryService;

    public DistributorOrderController(DistributorOrderQueryService distributorOrderQueryService) {
        this.distributorOrderQueryService = distributorOrderQueryService;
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

    @GetMapping("/{orderId}")
    public ApiResponse<DistributorOrderDetailView> getMyOrderDetail(@PathVariable long orderId) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return DistributorControllerSupport.success(
                distributorOrderQueryService.getMyOrderDetail(distributorId, orderId));
    }
}
