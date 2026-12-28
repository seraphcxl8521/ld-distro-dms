package com.ld.dms.order.application.query;

import java.time.LocalDateTime;

/**
 * 订单行 SKU 明细视图。
 */
public record OrderItemView(long orderItemId,
                            long orderId,
                            String externalItemId,
                            String externalSkuId,
                            String externalCategoryId,
                            String skuName,
                            int quantity,
                            long paidAmount,
                            long commissionableAmount,
                            int refundedQuantity,
                            long refundedAmount,
                            LocalDateTime createdAt) {
}
