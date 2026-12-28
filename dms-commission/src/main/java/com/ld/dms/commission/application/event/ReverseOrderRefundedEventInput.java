package com.ld.dms.commission.application.event;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 上游 ReverseOrderRefunded 事件的模块内输入模型（不依赖 dms-order）：仅保留逆向冲正所需字段。
 */
public record ReverseOrderRefundedEventInput(long tenantId,
                                             long reverseOrderId,
                                             String reverseNo,
                                             long orderId,
                                             long refundAmount,
                                             boolean hasItemDetail,
                                             List<ItemAllocationInput> itemAllocations,
                                             LocalDateTime refundedAt) {

    public ReverseOrderRefundedEventInput {
        itemAllocations = itemAllocations == null ? List.of() : List.copyOf(itemAllocations);
    }

    public record ItemAllocationInput(long orderItemId,
                                      long refundAmount,
                                      long cumRefundedAmount,
                                      long itemCommissionableAmount) {
    }
}
