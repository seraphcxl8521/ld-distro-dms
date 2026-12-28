package com.ld.dms.order.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.order.domain.ReverseRefundAllocator.AllocatedItemRefund;
import com.ld.dms.order.domain.ReverseRefundAllocator.RefundableItem;
import com.ld.dms.order.domain.ReverseRefundAllocator.RequestedItemRefund;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReverseRefundAllocatorTest {

    private static RefundableItem item(long id, long commissionable, long alreadyRefunded) {
        return new RefundableItem(id, commissionable, alreadyRefunded);
    }

    private static AllocatedItemRefund alloc(long id, long refund, long cum, long commissionable) {
        return new AllocatedItemRefund(id, refund, 0, cum, commissionable);
    }

    private static OrderItemEntity orderItem(long id, int quantity, long commissionable, int refundedQty, long refundedAmt) {
        OrderItemEntity entity = new OrderItemEntity();
        entity.setId(id);
        entity.setQuantity(quantity);
        entity.setCommissionableAmount(commissionable);
        entity.setRefundedQuantity(refundedQty);
        entity.setRefundedAmount(refundedAmt);
        return entity;
    }

    // ---------- 007 4.4：无行明细整单分摊 ----------

    @Test
    void wholeOrderAllocationConservesTotalWithLargestRemainingFirstTieBreak() {
        // S = 300, T = 100 -> floor: 33,33,33; delta=1 -> rem 相同按 id 升序，id=1 得 1
        List<RefundableItem> items = List.of(
                item(1, 100, 0),
                item(2, 100, 0),
                item(3, 100, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(100, items);

        assertThat(result).containsExactly(
                alloc(1, 34, 34, 100),
                alloc(2, 33, 33, 100),
                alloc(3, 33, 33, 100));
        assertThat(result.stream().mapToLong(AllocatedItemRefund::refundAmount).sum()).isEqualTo(100);
    }

    @Test
    void wholeOrderAllocationTailFillsLargestRemainingThenOrderItemIdAscending() {
        // rem 均为 200，S=600，T=101：floor 33,33,33 delta=2 -> rem 相同按 id 升序，id=10 一次补 min(2, 167) 得 2
        List<RefundableItem> items = List.of(
                item(30, 200, 0),
                item(10, 200, 0),
                item(20, 200, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(101, items);

        assertThat(result).containsExactly(
                alloc(10, 35, 35, 200),
                alloc(20, 33, 33, 200),
                alloc(30, 33, 33, 200));
    }

    @Test
    void wholeOrderAllocationRemainderGoesByRemainingDescThenIdAsc() {
        // rem: id=1 -> 500, id=2 -> 300, id=3 -> 200; S=1000, T=7
        // floor: 3, 2, 1 (sum 6), delta=1 -> 最大 rem = id=1 得 1 -> 4, 2, 1
        List<RefundableItem> items = List.of(
                item(1, 500, 0),
                item(2, 300, 0),
                item(3, 200, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(7, items);

        assertThat(result).containsExactly(
                alloc(1, 4, 4, 500),
                alloc(2, 2, 2, 300),
                alloc(3, 1, 1, 200));
    }

    @Test
    void wholeOrderAllocationSkipsFullyRefundedItemsAndUsesRemainingBase() {
        // rem: id=1 -> 0 (全退), id=2 -> 90, id=3 -> 10; S=100
        List<RefundableItem> items = List.of(
                item(1, 100, 100),
                item(2, 100, 10),
                item(3, 50, 40));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(100, items);

        assertThat(result).containsExactly(
                alloc(2, 90, 100, 100),
                alloc(3, 10, 50, 50));
        assertThat(result).noneMatch(a -> a.orderItemId() == 1);
    }

    @Test
    void wholeOrderAllocationAllowsFullRefundOfRemainingTotal() {
        List<RefundableItem> items = List.of(item(5, 70, 20), item(6, 30, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(80, items);

        assertThat(result).containsExactly(
                alloc(5, 50, 70, 70),
                alloc(6, 30, 30, 30));
    }

    @Test
    void wholeOrderAllocationMatchesCommissionTailMinDeltaSpace() {
        // 与 CommissionReversalCalculator 尾差算法一致：按 rem DESC + id ASC 依次补 min(delta, space)
        // rem=(5000,3000,2000), S=10000, T=3333 -> floor 1666,999,666 (sum 3331), delta=2
        // id=1: space=3334 -> 补 2 -> 1668,999,666；再退剩余 9999 时 id=1 仍剩 3332 与 999,666 对齐
        List<RefundableItem> items = List.of(
                item(1, 5000, 0),
                item(2, 3000, 0),
                item(3, 2000, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(3333, items);

        assertThat(result).containsExactly(
                alloc(1, 1668, 1668, 5000),
                alloc(2, 999, 999, 3000),
                alloc(3, 666, 666, 2000));
        assertThat(result.stream().mapToLong(AllocatedItemRefund::refundAmount).sum()).isEqualTo(3333);
    }

    @Test
    void wholeOrderAllocationA8ScenarioThenItemDetailRefundConservesTotal() {
        // A8：3 行各 100 分，整单退 2 -> delta=2 由 rem 最大且 id 最小者一次补齐 {1:2}
        List<RefundableItem> items = List.of(
                item(1, 100, 0),
                item(2, 100, 0),
                item(3, 100, 0));
        List<AllocatedItemRefund> whole = ReverseRefundAllocator.allocateWholeOrder(2, items);

        assertThat(whole).containsExactly(alloc(1, 2, 2, 100));

        // 后续 item-detail 退 item1 剩余 98 分，累计 100 不超限
        List<RefundableItem> afterWhole = List.of(
                item(1, 100, 2),
                item(2, 100, 0),
                item(3, 100, 0));
        List<AllocatedItemRefund> detail = ReverseRefundAllocator.allocateWithItemDetails(98, afterWhole,
                List.of(new RequestedItemRefund(1, 98, 0)));

        assertThat(detail).containsExactly(new AllocatedItemRefund(1, 98, 0, 100, 100));
    }

    @Test
    void wholeOrderAllocationDoesNotOverflowOnLargeAmounts() {
        long big = Long.MAX_VALUE / 2;
        List<RefundableItem> items = List.of(item(1, big, 0), item(2, big, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(big, items);

        assertThat(result).containsExactly(
                alloc(1, big / 2 + (big % 2), big / 2 + (big % 2), big),
                alloc(2, big / 2, big / 2, big));
        assertThat(result.stream().mapToLong(AllocatedItemRefund::refundAmount).sum()).isEqualTo(big);
    }

    @Test
    void wholeOrderAllocationDropsZeroAllocations() {
        // rem: 1000 与 1，T=1 -> floor 0, 0，delta=1 -> rem 最大 id=1 得 1
        List<RefundableItem> items = List.of(item(1, 1000, 0), item(2, 1, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(1, items);

        assertThat(result).containsExactly(alloc(1, 1, 1, 1000));
    }

    @Test
    void wholeOrderAllocationSumsToTotalAcrossManyItems() {
        List<RefundableItem> items = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            items.add(item(i, 100 * i, i % 3 == 0 ? 10 : 0));
        }
        long total = 1234;
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWholeOrder(total, items);

        assertThat(result.stream().mapToLong(AllocatedItemRefund::refundAmount).sum()).isEqualTo(total);
        for (AllocatedItemRefund a : result) {
            assertThat(a.refundAmount()).isPositive();
            assertThat(a.cumRefundedAmount()).isLessThanOrEqualTo(a.itemCommissionableAmount());
        }
    }

    static Stream<Arguments> invalidWholeOrderInputs() {
        return Stream.of(
                Arguments.of(0L, List.of(item(1, 100, 0)), ErrorCode.ORDER_AMOUNT_INVALID),
                Arguments.of(-1L, List.of(item(1, 100, 0)), ErrorCode.ORDER_AMOUNT_INVALID),
                Arguments.of(101L, List.of(item(1, 100, 0)), ErrorCode.REVERSE_AMOUNT_EXCEEDED),
                Arguments.of(51L, List.of(item(1, 100, 50)), ErrorCode.REVERSE_AMOUNT_EXCEEDED),
                Arguments.of(1L, List.of(item(1, 100, 100)), ErrorCode.REVERSE_AMOUNT_EXCEEDED),
                Arguments.of(1L, List.of(), ErrorCode.REVERSE_AMOUNT_EXCEEDED));
    }

    @ParameterizedTest
    @MethodSource("invalidWholeOrderInputs")
    void wholeOrderAllocationRejectsInvalidInputs(long total, List<RefundableItem> items, ErrorCode expected) {
        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWholeOrder(total, items))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }

    // ---------- 带行明细退款校验与分摊 ----------

    @Test
    void itemDetailAllocationValidatesAndReturnsCumulativeAmounts() {
        List<OrderItemEntity> items = List.of(
                orderItem(1, 5, 1000, 1, 200),
                orderItem(2, 2, 300, 0, 0));
        List<RequestedItemRefund> requests = List.of(
                new RequestedItemRefund(1, 150, 1),
                new RequestedItemRefund(2, 300, 2));

        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWithOrderItems(450, items, requests);

        assertThat(result).containsExactly(
                new AllocatedItemRefund(1, 150, 1, 350, 1000),
                new AllocatedItemRefund(2, 300, 2, 300, 300));
    }

    @Test
    void itemDetailAllocationWithRefundableItemsAllowsZeroQuantity() {
        List<RefundableItem> items = List.of(item(1, 100, 40), item(2, 50, 0));
        List<AllocatedItemRefund> result = ReverseRefundAllocator.allocateWithItemDetails(60, items,
                List.of(new RequestedItemRefund(1, 60, 0)));

        assertThat(result).containsExactly(new AllocatedItemRefund(1, 60, 0, 100, 100));
    }

    @Test
    void itemDetailRejectsAmountExceedingRemainingAfterWholeOrderRefund() {
        // 先无行明细整单退 100 分摊：id=1 得 34（rem 99），id=2 得 33，id=3 得 33
        List<RefundableItem> afterWhole = List.of(
                item(1, 100, 34), item(2, 100, 33), item(3, 100, 33));

        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWithItemDetails(67, afterWhole,
                List.of(new RequestedItemRefund(1, 67, 0))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.REVERSE_AMOUNT_EXCEEDED);
    }

    @Test
    void itemDetailRejectsQuantityExceedingRemaining() {
        List<OrderItemEntity> items = List.of(orderItem(1, 3, 300, 2, 200));

        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWithOrderItems(100, items,
                List.of(new RequestedItemRefund(1, 100, 2))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.REVERSE_QUANTITY_EXCEEDED);
    }

    @Test
    void itemDetailRejectsAmountMismatch() {
        List<RefundableItem> items = List.of(item(1, 100, 0), item(2, 100, 0));

        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWithItemDetails(50, items,
                List.of(new RequestedItemRefund(1, 20, 0), new RequestedItemRefund(2, 20, 0))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_AMOUNT_INVALID);
    }

    @Test
    void itemDetailRejectsDuplicateOrUnknownItem() {
        List<RefundableItem> items = List.of(item(1, 100, 0), item(2, 100, 0));

        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWithItemDetails(40, items,
                List.of(new RequestedItemRefund(1, 20, 0), new RequestedItemRefund(1, 20, 0))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_AMOUNT_INVALID);

        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWithItemDetails(40, items,
                List.of(new RequestedItemRefund(9, 40, 0))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_AMOUNT_INVALID);
    }

    @Test
    void itemDetailRejectsEmptyOrNonPositiveInputs() {
        List<RefundableItem> items = List.of(item(1, 100, 0));

        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWithItemDetails(0, items,
                List.of(new RequestedItemRefund(1, 0, 0))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_AMOUNT_INVALID);

        assertThatThrownBy(() -> ReverseRefundAllocator.allocateWithItemDetails(10, items,
                List.of(new RequestedItemRefund(1, 10, -1))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.REVERSE_QUANTITY_EXCEEDED);
    }
}
