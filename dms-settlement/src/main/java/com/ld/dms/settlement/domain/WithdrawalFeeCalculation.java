package com.ld.dms.settlement.domain;

/**
 * 提现费用计算结果：申请金额、手续费、实到金额与是否命中自动免审。
 */
public record WithdrawalFeeCalculation(
        long applyAmount,
        long feeAmount,
        long actualAmount,
        boolean autoApproved) {
}
