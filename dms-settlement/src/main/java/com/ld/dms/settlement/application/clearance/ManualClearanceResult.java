package com.ld.dms.settlement.application.clearance;

import com.ld.dms.settlement.api.SettlementAccountSnapshot;

/**
 * 人工核销结果：本次核销的各桶金额与核销后的账户快照。
 */
public record ManualClearanceResult(
        long tenantId,
        long distributorId,
        long clearedFrozenAmount,
        long clearedWithdrawableAmount,
        long clearedArrearsAmount,
        SettlementAccountSnapshot accountSnapshot) {
}
