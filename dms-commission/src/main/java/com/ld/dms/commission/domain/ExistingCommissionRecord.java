package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

/**
 * 历史已固化分润明细：原分润金额、累计已冲正金额与当前状态。
 */
public record ExistingCommissionRecord(long commissionRecordId,
                                       long orderId,
                                       long orderItemId,
                                       long beneficiaryDistributorId,
                                       CommissionType commissionType,
                                       Money commissionAmount,
                                       Money alreadyReversedAmount,
                                       CommissionStatus status) {

    public Money remainingReversible() {
        return commissionAmount.minus(alreadyReversedAmount);
    }
}
