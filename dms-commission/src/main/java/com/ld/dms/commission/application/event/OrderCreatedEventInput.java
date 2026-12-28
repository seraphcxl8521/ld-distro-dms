package com.ld.dms.commission.application.event;

import java.util.List;

/**
 * 上游 DistributionOrderCreated 事件的模块内输入模型（不依赖 dms-order）：仅保留算佣所需字段。
 */
public record OrderCreatedEventInput(long tenantId,
                                     long orderId,
                                     String orderNo,
                                     boolean isSelfPurchase,
                                     boolean selfPurchaseEnabled,
                                     List<OrderItemInput> items,
                                     List<AttributionNodeInput> attributionChain) {

    public OrderCreatedEventInput {
        items = items == null ? List.of() : List.copyOf(items);
        attributionChain = attributionChain == null ? List.of() : List.copyOf(attributionChain);
    }

    public record OrderItemInput(long orderItemId,
                                 String externalSkuId,
                                 String externalCategoryId,
                                 int quantity,
                                 long commissionableAmount) {
    }

    public record AttributionNodeInput(long distributorId,
                                       int tierLevel) {
    }
}
