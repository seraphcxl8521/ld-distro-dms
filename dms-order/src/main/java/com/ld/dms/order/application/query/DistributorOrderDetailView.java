package com.ld.dms.order.application.query;

import java.util.List;

/**
 * 分销商端直推订单详情视图：仅基础信息、订单行与逆向单摘要，不暴露归因快照与买家标识。
 */
public record DistributorOrderDetailView(DistributorOrderSummaryView order,
                                         List<OrderItemView> items,
                                         List<ReverseOrderSummaryView> reverseOrders) {

    public DistributorOrderDetailView {
        items = items == null ? List.of() : List.copyOf(items);
        reverseOrders = reverseOrders == null ? List.of() : List.copyOf(reverseOrders);
    }
}
