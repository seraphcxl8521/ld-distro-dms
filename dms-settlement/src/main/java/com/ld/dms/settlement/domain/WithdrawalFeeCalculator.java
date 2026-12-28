package com.ld.dms.settlement.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 提现费率与自动免审纯领域计算器。
 */
public final class WithdrawalFeeCalculator {

    private static final BigDecimal BPS_DENOMINATOR = BigDecimal.valueOf(10_000);

    private WithdrawalFeeCalculator() {
    }

    public static WithdrawalFeeCalculation calculate(long applyAmount,
                                                     long withdrawMinAmount,
                                                     int withdrawFeeRateBps,
                                                     long withdrawAutoApproveLimit) {
        if (applyAmount <= 0 || applyAmount < withdrawMinAmount) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_AMOUNT_INVALID, "提现金额低于门槛或不大于0");
        }
        if (withdrawFeeRateBps < 0 || withdrawFeeRateBps > 10_000) {
            throw new IllegalArgumentException("withdrawFeeRateBps must be within 0..10000");
        }
        long feeAmount = BigDecimal.valueOf(applyAmount)
                .multiply(BigDecimal.valueOf(withdrawFeeRateBps))
                .divide(BPS_DENOMINATOR, 0, RoundingMode.HALF_UP)
                .longValueExact();
        long actualAmount = applyAmount - feeAmount;
        if (actualAmount < 1) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_AMOUNT_INVALID, "提现实到金额不足1分");
        }
        boolean autoApproved = withdrawAutoApproveLimit > 0 && applyAmount <= withdrawAutoApproveLimit;
        return new WithdrawalFeeCalculation(applyAmount, feeAmount, actualAmount, autoApproved);
    }
}
