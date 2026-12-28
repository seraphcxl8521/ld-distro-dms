package com.ld.dms.order.application.query;

import java.util.List;

/**
 * 租户端订单详情视图：基础信息、订单行、完整归因快照与关联逆向单摘要。
 */
public record OrderDetailView(OrderSummaryView order,
                              List<OrderItemView> items,
                              AttributionSnapshotView attributionSnapshot,
                              List<ReverseOrderSummaryView> reverseOrders) {

    public OrderDetailView {
        items = items == null ? List.of() : List.copyOf(items);
        reverseOrders = reverseOrders == null ? List.of() : List.copyOf(reverseOrders);
    }
}
