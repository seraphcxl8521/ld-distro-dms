package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 租户端正向订单列表摘要视图。
 */
public record OrderSummaryView(long orderId,
                               String orderNo,
                               String externalOrderNo,
                               String channelCode,
                               long distributorId,
                               String buyerExternalId,
                               Boolean isSelfPurchase,
                               long totalPaidAmount,
                               long freightAmount,
                               long commissionableAmount,
                               long refundedAmount,
                               OrderStatus orderStatus,
                               Boolean settlementHold,
                               LocalDateTime receivedAt,
                               LocalDateTime expectedSettleAt,
                               LocalDateTime settledAt,
                               LocalDateTime createdAt) {
}
