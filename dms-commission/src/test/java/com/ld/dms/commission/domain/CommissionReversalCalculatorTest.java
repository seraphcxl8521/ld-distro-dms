package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommissionReversalCalculatorTest {

    private static final long ORDER_ID = 1001L;
    private static final long REVERSE_ORDER_ID = 9001L;

    private final CommissionReversalCalculator calculator = new CommissionReversalCalculator();

    private static Money cents(long cents) {
        return Money.ofCents(cents);
    }

    private static OrderItemRefundableState state(long itemId, long base, long alreadyRefunded) {
        return new OrderItemRefundableState(itemId, cents(base), cents(alreadyRefunded));
    }

    private static ExistingCommissionRecord record(long recordId, long itemId, CommissionType type,
                                                   long amount, long alreadyReversed, CommissionStatus status) {
        return new ExistingCommissionRecord(recordId, ORDER_ID, itemId, 3000L + recordId, type,
                cents(amount), cents(alreadyReversed), status);
    }

    private static OrderRefundInput itemRefund(long itemId, long amount) {
        return OrderRefundInput.forItems(REVERSE_ORDER_ID, ORDER_ID, Map.of(itemId, cents(amount)));
    }

    private static OrderRefundInput orderRefund(long total) {
        return OrderRefundInput.forOrderTotal(REVERSE_ORDER_ID, ORDER_ID, cents(total));
    }

    // ---------- 007 样例 B：三次部分退，第三次全退兜底归零 ----------

    @Test
    void sampleBThreePartialRefundsReachZeroWithFullRefundFallback() {
        long alreadyRefunded = 0;
        long alreadyReversed = 0;
        long[] refunds = {33, 33, 34};
        long[] expectedReversals = {3, 3, 4};
        CommissionStatus status = CommissionStatus.SETTLED;

        for (int i = 0; i < refunds.length; i++) {
            CommissionReversalResult result = calculator.calculate(
                    itemRefund(2001L, refunds[i]),
                    List.of(state(2001L, 100, alreadyRefunded)),
                    List.of(record(11L, 2001L, CommissionType.DIRECT, 10, alreadyReversed, status)));

            alreadyRefunded += refunds[i];
            assertThat(result.allocations()).containsExactly(
                    new ItemRefundAllocation(2001L, cents(refunds[i]), cents(alreadyRefunded), i == 2));

            assertThat(result.reversals()).hasSize(1);
            ReversalLine line = result.reversals().get(0);
            assertThat(line.reverseOrderId()).isEqualTo(REVERSE_ORDER_ID);
            assertThat(line.orderId()).isEqualTo(ORDER_ID);
            assertThat(line.orderItemId()).isEqualTo(2001L);
            assertThat(line.commissionRecordId()).isEqualTo(11L);
            assertThat(line.beneficiaryDistributorId()).isEqualTo(3011L);

            alreadyReversed += expectedReversals[i];
            CommissionStatus expectedStatus = i == 2 ? CommissionStatus.FULLY_REVERSED : status;
            assertThat(line.reversalAmount()).isEqualTo(cents(expectedReversals[i]));
            assertThat(line.targetStatus()).isEqualTo(expectedStatus);
            status = expectedStatus;
        }
        assertThat(alreadyReversed).isEqualTo(10);
        assertThat(status).isEqualTo(CommissionStatus.FULLY_REVERSED);
    }

    // ---------- 行级退款 ----------

    @Test
    void itemLevelSinglePartialRefundReversesEachRecordProportionally() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 33),
                List.of(state(2001L, 100, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 0, CommissionStatus.PENDING),
                        record(12L, 2001L, CommissionType.INDIRECT, 5, 0, CommissionStatus.SETTLED)));

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(33), cents(33), false));
        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(3), CommissionStatus.PENDING),
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 12L, 3012L, cents(1), CommissionStatus.SETTLED));
        assertThat(result.totalReversal()).isEqualTo(cents(4));
    }

    @Test
    void itemLevelOneShotFullRefundReversesRemainingAndMarksFullyReversed() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 100),
                List.of(state(2001L, 100, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 3, CommissionStatus.SETTLED),
                        record(12L, 2001L, CommissionType.TIER_DIFF, 7, 0, CommissionStatus.PENDING)));

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(100), cents(100), true));
        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(7), CommissionStatus.FULLY_REVERSED),
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 12L, 3012L, cents(7), CommissionStatus.FULLY_REVERSED));
        assertThat(result.totalReversal()).isEqualTo(cents(14));
    }

    @Test
    void itemLevelOneShotFullRefundReversesAllWhenNothingPreviouslyReversed() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 100),
                List.of(state(2001L, 100, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 0, CommissionStatus.PENDING)));

        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(10), CommissionStatus.FULLY_REVERSED));
    }

    @Test
    void itemLevelSkipsAlreadyFullyReversedRecord() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 100),
                List.of(state(2001L, 100, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 10, CommissionStatus.FULLY_REVERSED),
                        record(12L, 2001L, CommissionType.INDIRECT, 4, 0, CommissionStatus.PENDING)));

        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 12L, 3012L, cents(4), CommissionStatus.FULLY_REVERSED));
    }

    @Test
    void itemLevelPartialRefundCapsReversalAtRemainingReversible() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 50),
                List.of(state(2001L, 100, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 9, CommissionStatus.PENDING)));

        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(1), CommissionStatus.FULLY_REVERSED));
    }

    @Test
    void itemLevelZeroRawReversalProducesNoReversalLine() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 10),
                List.of(state(2001L, 100, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 1, 0, CommissionStatus.PENDING)));

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(10), cents(10), false));
        assertThat(result.reversals()).isEmpty();
        assertThat(result.totalReversal()).isEqualTo(Money.ZERO);
    }

    @Test
    void itemLevelAllocationsAreSortedByOrderItemId() {
        Map<Long, Money> refunds = new HashMap<>();
        refunds.put(2003L, cents(10));
        refunds.put(2001L, cents(20));
        refunds.put(2002L, cents(30));
        CommissionReversalResult result = calculator.calculate(
                OrderRefundInput.forItems(REVERSE_ORDER_ID, ORDER_ID, refunds),
                List.of(state(2001L, 100, 0), state(2002L, 100, 0), state(2003L, 100, 0)),
                List.of());

        assertThat(result.allocations()).extracting(ItemRefundAllocation::orderItemId)
                .containsExactly(2001L, 2002L, 2003L);
        assertThat(result.allocations()).extracting(a -> a.allocatedRefundAmount().cents())
                .containsExactly(20L, 30L, 10L);
        assertThat(result.reversals()).isEmpty();
    }

    @Test
    void itemLevelUsesAlreadyRefundedForCumulativeState() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 40),
                List.of(state(2001L, 100, 60)),
                List.of());

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(40), cents(100), true));
    }

    @Test
    void ignoresRecordsBelongingToOtherOrderItems() {
        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, 100),
                List.of(state(2001L, 100, 0), state(2002L, 100, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 0, CommissionStatus.PENDING),
                        record(12L, 2002L, CommissionType.DIRECT, 8, 0, CommissionStatus.PENDING)));

        assertThat(result.reversals()).extracting(ReversalLine::commissionRecordId).containsExactly(11L);
        assertThat(result.totalReversal()).isEqualTo(cents(10));
    }

    // ---------- 无行明细整单退款分摊 ----------

    @Test
    void orderLevelEqualRemaindersSpreadTailByOrderItemIdAscending() {
        CommissionReversalResult result = calculator.calculate(
                orderRefund(100),
                List.of(state(2003L, 100, 0), state(2001L, 100, 0), state(2002L, 100, 0)),
                List.of());

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(34), cents(34), false),
                new ItemRefundAllocation(2002L, cents(33), cents(33), false),
                new ItemRefundAllocation(2003L, cents(33), cents(33), false));
        assertThat(sumAllocated(result)).isEqualTo(100L);
    }

    @Test
    void orderLevelTailPrefersLargerRemainingAndSkipsZeroAllocationRows() {
        // rem: id1=1, id2=2, id3=4, S=7, T=6 -> floor [0, 1, 3], delta=2 -> id3(+1)=4, id2(+1)=2
        CommissionReversalResult result = calculator.calculate(
                orderRefund(6),
                List.of(state(2001L, 1, 0), state(2002L, 2, 0), state(2003L, 4, 0)),
                List.of());

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2002L, cents(2), cents(2), true),
                new ItemRefundAllocation(2003L, cents(4), cents(4), true));
        assertThat(sumAllocated(result)).isEqualTo(6L);
    }

    @Test
    void orderLevelTailRespectsPerRowSpaceCap() {
        // rem: id1=100, id2=1, id3=1, S=102, T=101 -> floor [99, 0, 0], delta=2
        // id1 space=1 -> +1 (100), id2 rem=1 -> +1 (1), id3 stays 0
        CommissionReversalResult result = calculator.calculate(
                orderRefund(101),
                List.of(state(2001L, 100, 0), state(2002L, 1, 0), state(2003L, 1, 0)),
                List.of());

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(100), cents(100), true),
                new ItemRefundAllocation(2002L, cents(1), cents(1), true));
        assertThat(sumAllocated(result)).isEqualTo(101L);
    }

    @Test
    void orderLevelFullRefundMarksAllocationsFullyRefundedAndReversesRemaining() {
        CommissionReversalResult result = calculator.calculate(
                orderRefund(110),
                List.of(state(2001L, 100, 40), state(2002L, 50, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 7, 2, CommissionStatus.PENDING),
                        record(12L, 2002L, CommissionType.INDIRECT, 3, 0, CommissionStatus.SETTLED)));

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(60), cents(100), true),
                new ItemRefundAllocation(2002L, cents(50), cents(50), true));
        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(5), CommissionStatus.FULLY_REVERSED),
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2002L, 12L, 3012L, cents(3), CommissionStatus.FULLY_REVERSED));
        assertThat(result.totalReversal()).isEqualTo(cents(8));
    }

    @Test
    void orderLevelPartialRefundKeepsCumulativeAndReversesProportionally() {
        // rem: id1=100, id2=40, S=140, T=28 -> floor [20, 8], delta=0
        CommissionReversalResult result = calculator.calculate(
                orderRefund(28),
                List.of(state(2001L, 100, 0), state(2002L, 50, 10)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 0, CommissionStatus.PENDING),
                        record(12L, 2002L, CommissionType.DIRECT, 10, 0, CommissionStatus.PENDING)));

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(20), cents(20), false),
                new ItemRefundAllocation(2002L, cents(8), cents(18), false));
        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(2), CommissionStatus.PENDING),
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2002L, 12L, 3012L, cents(1), CommissionStatus.PENDING));
    }

    @Test
    void orderLevelConservesTotalForEveryPossibleRefundTotal() {
        List<OrderItemRefundableState> states = List.of(
                state(2004L, 51, 0),
                state(2002L, 29, 0),
                state(2001L, 7, 0),
                state(2003L, 13, 0),
                state(2005L, 20, 20));
        long totalRemaining = 100;
        for (long total = 1; total <= totalRemaining; total++) {
            CommissionReversalResult result = calculator.calculate(orderRefund(total), states, List.of());

            long sum = sumAllocated(result);
            assertThat(sum).as("total=%d", total).isEqualTo(total);
            for (ItemRefundAllocation allocation : result.allocations()) {
                OrderItemRefundableState state = states.stream()
                        .filter(s -> s.orderItemId() == allocation.orderItemId()).findFirst().orElseThrow();
                assertThat(allocation.allocatedRefundAmount().cents()).isPositive()
                        .isLessThanOrEqualTo(state.remainingRefundable().cents());
                assertThat(allocation.cumulativeRefundedAmount())
                        .isEqualTo(state.alreadyRefundedAmount().plus(allocation.allocatedRefundAmount()));
                assertThat(allocation.fullyRefunded())
                        .isEqualTo(allocation.cumulativeRefundedAmount().equals(state.commissionableAmount()));
            }
            List<Long> ids = result.allocations().stream().map(ItemRefundAllocation::orderItemId).toList();
            assertThat(ids).isSorted();
        }
    }

    @Test
    void orderLevelSampleBFallbackTriggersThroughAllocation() {
        // 单行场景：整单退款 34 补到已退 66 = 100，触发全退兜底
        CommissionReversalResult result = calculator.calculate(
                orderRefund(34),
                List.of(state(2001L, 100, 66)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, 10, 6, CommissionStatus.PENDING)));

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(34), cents(100), true));
        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(4), CommissionStatus.FULLY_REVERSED));
    }

    // ---------- 大数防溢出 ----------

    @Test
    void itemLevelReversalUsesBigIntegerForLargeProducts() {
        long base = 8_000_000_000_000_000_000L;
        long commission = 4_000_000_000_000_000_000L;
        long refund = 4_000_000_000_000_000_000L;

        CommissionReversalResult result = calculator.calculate(
                itemRefund(2001L, refund),
                List.of(state(2001L, base, 0)),
                List.of(record(11L, 2001L, CommissionType.DIRECT, commission, 0, CommissionStatus.PENDING)));

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(refund), cents(refund), false));
        assertThat(result.reversals()).containsExactly(
                new ReversalLine(REVERSE_ORDER_ID, ORDER_ID, 2001L, 11L, 3011L, cents(2_000_000_000_000_000_000L),
                        CommissionStatus.PENDING));
    }

    @Test
    void orderLevelAllocationUsesBigIntegerForLargeProducts() {
        long rem1 = 6_000_000_000_000_000_000L;
        long rem2 = 2_000_000_000_000_000_000L;
        long total = 4_000_000_000_000_000_000L;

        CommissionReversalResult result = calculator.calculate(
                orderRefund(total),
                List.of(state(2001L, rem1, 0), state(2002L, rem2, 0)),
                List.of());

        assertThat(result.allocations()).containsExactly(
                new ItemRefundAllocation(2001L, cents(3_000_000_000_000_000_000L), cents(3_000_000_000_000_000_000L), false),
                new ItemRefundAllocation(2002L, cents(1_000_000_000_000_000_000L), cents(1_000_000_000_000_000_000L), false));
    }

    // ---------- 异常校验 ----------

    @Test
    void itemLevelRejectsZeroRefund() {
        assertThatThrownBy(() -> calculator.calculate(
                itemRefund(2001L, 0),
                List.of(state(2001L, 100, 0)),
                List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void itemLevelRejectsNegativeRefund() {
        assertThatThrownBy(() -> calculator.calculate(
                itemRefund(2001L, -1),
                List.of(state(2001L, 100, 0)),
                List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void itemLevelRejectsRefundExceedingRemainingRefundable() {
        assertThatThrownBy(() -> calculator.calculate(
                itemRefund(2001L, 61),
                List.of(state(2001L, 100, 40)),
                List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void itemLevelRejectsUnknownOrderItemId() {
        assertThatThrownBy(() -> calculator.calculate(
                itemRefund(2999L, 10),
                List.of(state(2001L, 100, 0)),
                List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void itemLevelRejectsEmptyRefundLinesWithoutOrderTotal() {
        OrderRefundInput empty = new OrderRefundInput(REVERSE_ORDER_ID, ORDER_ID, Map.of(), null);
        assertThatThrownBy(() -> calculator.calculate(empty, List.of(state(2001L, 100, 0)), List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void orderLevelRejectsZeroOrNegativeTotal() {
        List<OrderItemRefundableState> states = List.of(state(2001L, 100, 0));
        assertThatThrownBy(() -> calculator.calculate(orderRefund(0), states, List.of()))
                .isInstanceOf(CommissionDomainException.class);
        assertThatThrownBy(() -> calculator.calculate(orderRefund(-5), states, List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void orderLevelRejectsTotalExceedingRemainingRefundable() {
        List<OrderItemRefundableState> states = List.of(state(2001L, 100, 40), state(2002L, 50, 10));
        assertThatThrownBy(() -> calculator.calculate(orderRefund(101), states, List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void orderLevelRejectsWhenNoRowHasRemainingRefundable() {
        List<OrderItemRefundableState> states = List.of(state(2001L, 100, 100), state(2002L, 50, 50));
        assertThatThrownBy(() -> calculator.calculate(orderRefund(1), states, List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void nullArgumentsRejectedWithDomainException() {
        List<OrderItemRefundableState> states = List.of(state(2001L, 100, 0));
        assertThatThrownBy(() -> calculator.calculate(null, states, List.of()))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("refundInput");
        assertThatThrownBy(() -> calculator.calculate(orderRefund(10), null, List.of()))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("itemStates");
        assertThatThrownBy(() -> calculator.calculate(orderRefund(10), states, null))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("existingRecords");
    }

    private static long sumAllocated(CommissionReversalResult result) {
        List<ItemRefundAllocation> allocations = new ArrayList<>(result.allocations());
        long sum = 0;
        for (ItemRefundAllocation allocation : allocations) {
            sum += allocation.allocatedRefundAmount().cents();
        }
        return sum;
    }
}
