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
                                      ReverseType reverseType,
                                      ReverseOrderStatus status,
                                      long refundAmount,
                                      boolean hasItemDetail,
                                      LocalDateTime refundedAt,
                                      LocalDateTime createdAt) {
}
