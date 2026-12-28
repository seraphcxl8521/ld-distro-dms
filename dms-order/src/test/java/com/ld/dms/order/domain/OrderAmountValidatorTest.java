package com.ld.dms.order.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderAmountValidatorTest {

    private static ItemInput item(String id, int qty, long paid, Long commissionable) {
        return new ItemInput(id, "sku-" + id, "cat-" + id, "SKU " + id, qty, paid, commissionable);
    }

    private static CreatePaidOrderCommand command(long totalPaid, long freight, List<ItemInput> items) {
        return new CreatePaidOrderCommand("MALL", "EXT-1", 100L, "buyer-1", false, totalPaid, freight, items);
    }

    private static void assertError(CreatePaidOrderCommand command, ErrorCode expected) {
        assertThatThrownBy(() -> OrderAmountValidator.validate(command))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }

    @Test
    void validOrderReturnsSumOfEffectiveCommissionable() {
        CreatePaidOrderCommand cmd = command(1000, 100, List.of(
                item("a", 1, 400, null),
                item("b", 2, 500, 300L)));

        assertThat(OrderAmountValidator.validate(cmd)).isEqualTo(700);
    }

    @Test
    void commissionableDefaultsToPaidAmount() {
        CreatePaidOrderCommand cmd = command(250, 0, List.of(item("a", 1, 250, null)));

        assertThat(OrderAmountValidator.validate(cmd)).isEqualTo(250);
    }

    @Test
    void commissionableGreaterThanPaidIsRejected() {
        assertError(command(200, 0, List.of(item("a", 1, 200, 201L))), ErrorCode.ORDER_AMOUNT_INVALID);
    }

    @Test
    void negativeCommissionableIsRejected() {
        assertError(command(200, 0, List.of(item("a", 1, 200, -1L))), ErrorCode.ORDER_AMOUNT_INVALID);
    }

    @Test
    void zeroTotalCommissionableIsRejected() {
        assertError(command(200, 0, List.of(item("a", 1, 200, 0L))), ErrorCode.ORDER_AMOUNT_INVALID);
        assertError(command(0, 0, List.of(item("a", 1, 0, null))), ErrorCode.ORDER_AMOUNT_INVALID);
    }

    @Test
    void freightCountsTowardTotalConservation() {
        CreatePaidOrderCommand ok = command(1100, 100, List.of(item("a", 1, 1000, null)));
        assertThat(OrderAmountValidator.validate(ok)).isEqualTo(1000);

        CreatePaidOrderCommand mismatch = command(1000, 100, List.of(item("a", 1, 1000, null)));
        assertError(mismatch, ErrorCode.ORDER_AMOUNT_INVALID);
    }

    static Stream<Arguments> invalidCommands() {
        return Stream.of(
                Arguments.of(command(100, 0, List.of())),
                Arguments.of(command(100, 0, null)),
                Arguments.of(command(100, 0, List.of(item("a", 0, 100, null)))),
                Arguments.of(command(100, 0, List.of(item("a", -1, 100, null)))),
                Arguments.of(command(100, 0, List.of(item("a", 1, -100, null)))),
                Arguments.of(command(-1, 0, List.of(item("a", 1, -1, null)))),
                Arguments.of(command(100, -1, List.of(item("a", 1, 101, null)))),
                Arguments.of(command(200, 0, List.of(item("a", 1, 100, null), item("a", 1, 100, null)))),
                Arguments.of(command(100, 0, List.of(item(" ", 1, 100, null)))),
                Arguments.of(command(100, 0, List.of(item(null, 1, 100, null)))));
    }

    @ParameterizedTest
    @MethodSource("invalidCommands")
    void invalidCommandsAreRejected(CreatePaidOrderCommand cmd) {
        assertError(cmd, ErrorCode.ORDER_AMOUNT_INVALID);
    }

    @Test
    void nullCommandIsRejected() {
        assertError(null, ErrorCode.ORDER_AMOUNT_INVALID);
    }

    // ---------- 幂等重放指纹 ----------

    private static DistributionOrderEntity existing(long distributorId, long totalPaid, long commissionable) {
        DistributionOrderEntity order = new DistributionOrderEntity();
        order.setDistributorId(distributorId);
        order.setTotalPaidAmount(totalPaid);
        order.setCommissionableAmount(commissionable);
        return order;
    }

    @Test
    void fingerprintMatchesWhenAllCoreFieldsEqual() {
        CreatePaidOrderCommand cmd = command(1000, 100, List.of(
                item("a", 1, 400, null), item("b", 1, 500, 300L)));

        assertThat(OrderAmountValidator.matchesFingerprint(existing(100L, 1000, 700), 2, cmd, 700)).isTrue();
    }

    @Test
    void fingerprintMismatchOnAnyDifference() {
        CreatePaidOrderCommand cmd = command(1000, 100, List.of(
                item("a", 1, 400, null), item("b", 1, 500, 300L)));

        assertThat(OrderAmountValidator.matchesFingerprint(existing(101L, 1000, 700), 2, cmd, 700)).isFalse();
        assertThat(OrderAmountValidator.matchesFingerprint(existing(100L, 1001, 700), 2, cmd, 700)).isFalse();
        assertThat(OrderAmountValidator.matchesFingerprint(existing(100L, 1000, 701), 2, cmd, 700)).isFalse();
        assertThat(OrderAmountValidator.matchesFingerprint(existing(100L, 1000, 700), 3, cmd, 700)).isFalse();
        assertThat(OrderAmountValidator.matchesFingerprint(null, 2, cmd, 700)).isFalse();
    }
}
