package com.ld.dms.tenant.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantSettingValidatorTest {

    private static TenantSettingSnapshot snapshot(int windowDays, int depth, long minAmount, int feeBps, long autoLimit) {
        return new TenantSettingSnapshot(1L, false, false, windowDays, depth, minAmount, feeBps, autoLimit);
    }

    private static void assertBadRequest(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 15, 90})
    void acceptsSettlementWindowDaysInRange(int days) {
        assertThatCode(() -> TenantSettingValidator.validate(snapshot(days, 2, 0L, 0, 0L))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 91, Integer.MAX_VALUE})
    void rejectsSettlementWindowDaysOutOfRange(int days) {
        assertBadRequest(() -> TenantSettingValidator.validate(snapshot(days, 2, 0L, 0, 0L)));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void acceptsMaxCommissionDepthInRange(int depth) {
        assertThatCode(() -> TenantSettingValidator.validate(snapshot(7, depth, 0L, 0, 0L))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 4, Integer.MAX_VALUE})
    void rejectsMaxCommissionDepthOutOfRange(int depth) {
        assertBadRequest(() -> TenantSettingValidator.validate(snapshot(7, depth, 0L, 0, 0L)));
    }

    @Test
    void acceptsNonNegativeAmounts() {
        assertThatCode(() -> TenantSettingValidator.validate(7, 2, 0L, 0, 0L)).doesNotThrowAnyException();
        assertThatCode(() -> TenantSettingValidator.validate(7, 2, Long.MAX_VALUE, 5000, Long.MAX_VALUE))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsNegativeWithdrawMinAmount() {
        assertBadRequest(() -> TenantSettingValidator.validate(snapshot(7, 2, -1L, 0, 0L)));
    }

    @Test
    void rejectsNegativeWithdrawAutoApproveLimit() {
        assertBadRequest(() -> TenantSettingValidator.validate(snapshot(7, 2, 0L, 0, -1L)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 100, 5000})
    void acceptsWithdrawFeeRateBpsInRange(int bps) {
        assertThatCode(() -> TenantSettingValidator.validate(snapshot(7, 2, 0L, bps, 0L))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 5001, Integer.MAX_VALUE})
    void rejectsWithdrawFeeRateBpsOutOfRange(int bps) {
        assertBadRequest(() -> TenantSettingValidator.validate(snapshot(7, 2, 0L, bps, 0L)));
    }
}
