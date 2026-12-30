package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;

import java.time.LocalDateTime;

/**
 * 逆向售后单摘要视图。
 */
public record ReverseOrderSummaryView(long reverseOrderId,
                                      String reverseNo,
                                      String externalReverseNo,
                                      long orderId,
                                      long distributorId,
                                      ReverseType reverseType,
                                      ReverseOrderStatus status,
                                      long refundAmount,
                                      boolean hasItemDetail,
                                      LocalDateTime appliedAt,
                                      LocalDateTime refundedAt,
                                      LocalDateTime closedAt,
                                      LocalDateTime createdAt) {

    public ReverseOrderSummaryView(long reverseOrderId,
                                   String reverseNo,
                                   String externalReverseNo,
                                   long orderId,
                                   ReverseType reverseType,
                                   ReverseOrderStatus status,
                                   long refundAmount,
                                   boolean hasItemDetail,
                                   LocalDateTime appliedAt,
                                   LocalDateTime refundedAt,
                                   LocalDateTime closedAt,
                                   LocalDateTime createdAt) {
        this(reverseOrderId, reverseNo, externalReverseNo, orderId, 0L, reverseType, status,
                refundAmount, hasItemDetail, appliedAt, refundedAt, closedAt, createdAt);
    }

    public ReverseOrderSummaryView(long reverseOrderId,
                                   String reverseNo,
                                   String externalReverseNo,
                                   long orderId,
                                   ReverseType reverseType,
                                   ReverseOrderStatus status,
                                   long refundAmount,
                                   boolean hasItemDetail,
                                   LocalDateTime refundedAt,
                                   LocalDateTime createdAt) {
        this(reverseOrderId, reverseNo, externalReverseNo, orderId, 0L, reverseType, status,
                refundAmount, hasItemDetail, null, refundedAt, null, createdAt);
    }
}
