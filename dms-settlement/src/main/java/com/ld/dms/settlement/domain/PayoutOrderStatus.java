package com.ld.dms.settlement.domain;

/**
 * 打款执行单状态。
 */
public enum PayoutOrderStatus {
    INIT,
    PAYING,
    PAID,
    PAY_FAILED
}
