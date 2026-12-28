package com.ld.dms.settlement.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WithdrawalFeeCalculatorTest {

    @Test
    void zeroFeeKeepsFullAmount() {
        WithdrawalFeeCalculation result = WithdrawalFeeCalculator.calculate(1000L, 100L, 0, 0);

        assertThat(result.applyAmount()).isEqualTo(1000L);
        assertThat(result.feeAmount()).isZero();
        assertThat(result.actualAmount()).isEqualTo(1000L);
        assertThat(result.autoApproved()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "1005, 150, 15, 990",
            "1005, 50, 5, 1000",
            "100, 500, 5, 95",
            "1, 50, 0, 1"
    })
    void feeUsesHalfUpRounding(long applyAmount, int rateBps, long expectedFee, long expectedActual) {
        WithdrawalFeeCalculation result = WithdrawalFeeCalculator.calculate(applyAmount, 1L, rateBps, 0L);

        assertThat(result.feeAmount()).isEqualTo(expectedFee);
        assertThat(result.actualAmount()).isEqualTo(expectedActual);
    }

    @Test
    void oneCentAtFiftyPercentIsRejected() {
        assertThatThrownBy(() -> WithdrawalFeeCalculator.calculate(1L, 0L, 5000, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WITHDRAWAL_AMOUNT_INVALID);
    }

    @Test
    void belowMinimumAmountIsRejected() {
        assertThatThrownBy(() -> WithdrawalFeeCalculator.calculate(99L, 100L, 0, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WITHDRAWAL_AMOUNT_INVALID);

        assertThatThrownBy(() -> WithdrawalFeeCalculator.calculate(0L, 0L, 0, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WITHDRAWAL_AMOUNT_INVALID);

        assertThatThrownBy(() -> WithdrawalFeeCalculator.calculate(-1L, 0L, 0, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WITHDRAWAL_AMOUNT_INVALID);
    }

    @Test
    void invalidFeeRateIsRejected() {
        assertThatThrownBy(() -> WithdrawalFeeCalculator.calculate(1000L, 0L, -1, 0L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WithdrawalFeeCalculator.calculate(1000L, 0L, 10_001, 0L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void autoApproveBoundary() {
        assertThat(WithdrawalFeeCalculator.calculate(1000L, 0L, 0, 0L).autoApproved()).isFalse();
        assertThat(WithdrawalFeeCalculator.calculate(1000L, 0L, 0, 1000L).autoApproved()).isTrue();
        assertThat(WithdrawalFeeCalculator.calculate(1001L, 0L, 0, 1000L).autoApproved()).isFalse();
        assertThat(WithdrawalFeeCalculator.calculate(999L, 0L, 0, 1000L).autoApproved()).isTrue();
    }
}
