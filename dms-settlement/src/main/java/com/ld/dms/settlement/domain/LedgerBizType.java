package com.ld.dms.settlement.domain;

/**
 * 资金流水业务类型。
 */
public enum LedgerBizType {
    COMM_FREEZE,
    COMM_SETTLE,
    ARREARS_OFFSET,
    REV_DEDUCT_FROZEN,
    REV_DEDUCT_WITHDRAWABLE,
    REV_TO_ARREARS,
    WITHDRAW_FREEZE,
    WITHDRAW_SUCCESS,
    WITHDRAW_REFUND,
    MANUAL_CLEARANCE
}
