package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

/**
 * 正向分润明细：单个受益人的一条分润行。
 */
public record CommissionLine(long orderId,
                             long orderItemId,
                             long beneficiaryDistributorId,
                             CommissionType commissionType,
                             int depthLevel,
                             CalculationMode calculationMode,
                             Money commissionableAmount,
                             RateBps rateBps,
                             Money commissionAmount) {
}
