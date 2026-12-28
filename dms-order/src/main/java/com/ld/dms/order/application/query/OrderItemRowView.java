package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 分销订单行（SKU 拆行）独立列表视图：携带行字段与主单关键字段。
 */
public record OrderItemRowView(long itemId,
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
                               String orderNo,
                               String externalOrderNo,
                               String channelCode,
                               long distributorId,
                               OrderStatus orderStatus,
                               LocalDateTime paidAt,
                               LocalDateTime shippedAt,
                               LocalDateTime receivedAt,
                               LocalDateTime settledAt,
                               LocalDateTime closedAt,
                               LocalDateTime orderCreatedAt) {
}
