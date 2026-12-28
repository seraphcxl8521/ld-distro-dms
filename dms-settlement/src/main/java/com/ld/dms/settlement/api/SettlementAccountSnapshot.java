package com.ld.dms.settlement.api;

/**
 * 结算账户四桶快照（只读）。
 */
public record SettlementAccountSnapshot(
        long tenantId,
        long distributorId,
        long frozenAmount,
        long withdrawableAmount,
        long pendingWithdrawAmount,
        long arrearsAmount,
        String status) {

    public boolean hasAnyUnsettledBalance() {
        return frozenAmount > 0 || withdrawableAmount > 0 || arrearsAmount > 0;
    }

    public boolean hasPendingWithdraw() {
        return pendingWithdrawAmount > 0;
    }
}
