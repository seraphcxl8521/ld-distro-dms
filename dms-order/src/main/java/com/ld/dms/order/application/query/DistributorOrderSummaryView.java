package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 分销商端订单摘要视图：不暴露外部买家标识与完整归因链。
 */
public record DistributorOrderSummaryView(long orderId,
                                          String orderNo,
                                          String externalOrderNo,
                                          String channelCode,
                                          long distributorId,
                                          Boolean isSelfPurchase,
                                          long totalPaidAmount,
                                          long freightAmount,
                                          long commissionableAmount,
                                          long refundedAmount,
                                          OrderStatus orderStatus,
                                          Boolean settlementHold,
                                          LocalDateTime paidAt,
                                          LocalDateTime shippedAt,
                                          LocalDateTime receivedAt,
                                          LocalDateTime expectedSettleAt,
                                          LocalDateTime settledAt,
                                          LocalDateTime closedAt,
                                          LocalDateTime createdAt) {

    public DistributorOrderSummaryView(long orderId,
                                       String orderNo,
                                       String externalOrderNo,
                                       String channelCode,
                                       long distributorId,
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
        this(orderId, orderNo, externalOrderNo, channelCode, distributorId, isSelfPurchase,
                totalPaidAmount, freightAmount, commissionableAmount, refundedAmount, orderStatus, settlementHold,
                null, null, receivedAt, expectedSettleAt, settledAt, null, createdAt);
    }
}
