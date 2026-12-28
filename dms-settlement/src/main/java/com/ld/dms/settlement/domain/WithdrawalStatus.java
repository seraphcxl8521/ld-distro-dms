package com.ld.dms.settlement.domain;

/**
 * 提现申请单状态。
 */
public enum WithdrawalStatus {
    PENDING_REVIEW,
    APPROVED,
    REJECTED,
    PAYING,
    PAID,
    PAY_FAILED,
    TERMINATED;

    public boolean isTerminal() {
        return this == REJECTED || this == PAID || this == TERMINATED;
    }
}
