package com.ld.dms.commission.application.query;

import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;

import java.time.LocalDateTime;

/**
 * 分润冲正流水只读视图。
 */
public record CommissionReversalView(long id,
                                     long reverseOrderId,
                                     long orderId,
                                     long orderItemId,
                                     long commissionRecordId,
                                     long beneficiaryDistributorId,
                                     long reversalAmount,
                                     ReversalSourceStatus sourceStatus,
                                     LocalDateTime createdAt,
                                     LocalDateTime updatedAt) {
}
