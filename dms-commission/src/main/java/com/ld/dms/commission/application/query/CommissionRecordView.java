package com.ld.dms.commission.application.query;

import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;

import java.time.LocalDateTime;

/**
 * 分润明细只读视图。
 */
public record CommissionRecordView(long id,
                                   long orderId,
                                   long orderItemId,
                                   long beneficiaryDistributorId,
                                   CommissionType commissionType,
                                   int depthLevel,
                                   long commissionableAmount,
                                   int rateBps,
                                   long commissionAmount,
                                   long reversedAmount,
                                   CommissionStatus status,
                                   LocalDateTime settledAt,
                                   LocalDateTime reversedAt,
                                   LocalDateTime createdAt,
                                   LocalDateTime updatedAt) {
}
