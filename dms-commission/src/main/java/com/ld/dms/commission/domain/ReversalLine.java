package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

/**
 * 逆向冲正明细：对应单条历史分润记录的本次冲正额与目标状态。
 */
public record ReversalLine(long reverseOrderId,
                           long orderId,
                           long orderItemId,
                           long commissionRecordId,
                           long beneficiaryDistributorId,
                           Money reversalAmount,
                           CommissionStatus targetStatus) {
}
