package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 逆向冲正与尾差守恒引擎：仅依赖订单行可退状态、历史已固化分润明细与本次退款输入，绝不读取分润规则。
 * 整单无明细退款按剩余可退金额分摊并补尾差，行级冲正按比例向下取整，全额退完时兜底冲尽剩余分润。
 */
public class CommissionReversalCalculator {

    public CommissionReversalResult calculate(OrderRefundInput refundInput,
                                              List<OrderItemRefundableState> itemStates,
                                              List<ExistingCommissionRecord> existingRecords) {
        if (refundInput == null) {
            throw new CommissionDomainException("refundInput must not be null");
        }
        if (itemStates == null) {
            throw new CommissionDomainException("itemStates must not be null");
        }
        if (existingRecords == null) {
            throw new CommissionDomainException("existingRecords must not be null");
        }

        Map<Long, OrderItemRefundableState> statesById = new HashMap<>();
        for (OrderItemRefundableState state : itemStates) {
            statesById.put(state.orderItemId(), state);
        }

        List<ItemRefundAllocation> allocations = refundInput.isOrderLevelRefund()
                ? allocateOrderLevel(refundInput.orderRefundTotal(), itemStates)
                : allocateItemLevel(refundInput.itemRefunds(), statesById);

        List<ReversalLine> reversals = new ArrayList<>();
        for (ItemRefundAllocation allocation : allocations) {
            OrderItemRefundableState state = statesById.get(allocation.orderItemId());
            long base = state.commissionableAmount().cents();
            long refund = allocation.allocatedRefundAmount().cents();
            for (ExistingCommissionRecord record : existingRecords) {
                if (record.orderItemId() != allocation.orderItemId()) {
                    continue;
                }
                long remaining = record.remainingReversible().cents();
                if (remaining <= 0) {
                    continue;
                }
                long commission = record.commissionAmount().cents();
                long reversal = allocation.fullyRefunded()
                        ? remaining
                        : Math.min(mulDiv(commission, refund, base), remaining);
                if (reversal <= 0) {
                    continue;
                }
                CommissionStatus targetStatus = record.alreadyReversedAmount().cents() + reversal == commission
                        ? CommissionStatus.FULLY_REVERSED
                        : record.status();
                reversals.add(new ReversalLine(refundInput.reverseOrderId(),
                        refundInput.orderId(),
                        record.orderItemId(),
                        record.commissionRecordId(),
                        record.beneficiaryDistributorId(),
                        Money.ofCents(reversal),
                        targetStatus));
            }
        }
        return new CommissionReversalResult(allocations, reversals);
    }

    private List<ItemRefundAllocation> allocateItemLevel(Map<Long, Money> itemRefunds,
                                                         Map<Long, OrderItemRefundableState> statesById) {
        if (itemRefunds.isEmpty()) {
            throw new CommissionDomainException("refund input must carry item refunds or order refund total");
        }
        List<Long> itemIds = new ArrayList<>(itemRefunds.keySet());
        itemIds.sort(Comparator.naturalOrder());
        List<ItemRefundAllocation> allocations = new ArrayList<>(itemIds.size());
        for (Long itemId : itemIds) {
            OrderItemRefundableState state = statesById.get(itemId);
            if (state == null) {
                throw new CommissionDomainException("unknown orderItemId: " + itemId);
            }
            long refund = itemRefunds.get(itemId).cents();
            if (refund <= 0) {
                throw new CommissionDomainException("refund amount must be positive for orderItemId: " + itemId);
            }
            if (refund > state.remainingRefundable().cents()) {
                throw new CommissionDomainException("refund exceeds remaining refundable amount for orderItemId: " + itemId);
            }
            allocations.add(toAllocation(state, refund));
        }
        return allocations;
    }

    private List<ItemRefundAllocation> allocateOrderLevel(Money orderRefundTotal,
                                                          List<OrderItemRefundableState> itemStates) {
        long total = orderRefundTotal.cents();
        if (total <= 0) {
            throw new CommissionDomainException("order refund total must be positive");
        }
        List<OrderItemRefundableState> rows = new ArrayList<>();
        BigInteger sumRemaining = BigInteger.ZERO;
        for (OrderItemRefundableState state : itemStates) {
            long remaining = state.remainingRefundable().cents();
            if (remaining > 0) {
                rows.add(state);
                sumRemaining = sumRemaining.add(BigInteger.valueOf(remaining));
            }
        }
        BigInteger bigTotal = BigInteger.valueOf(total);
        if (bigTotal.compareTo(sumRemaining) > 0) {
            throw new CommissionDomainException("order refund total exceeds total remaining refundable amount");
        }
        rows.sort(Comparator.comparingLong(OrderItemRefundableState::orderItemId));

        long[] allocated = new long[rows.size()];
        long allocatedSum = 0;
        for (int i = 0; i < rows.size(); i++) {
            long remaining = rows.get(i).remainingRefundable().cents();
            allocated[i] = bigTotal.multiply(BigInteger.valueOf(remaining)).divide(sumRemaining).longValueExact();
            allocatedSum = Math.addExact(allocatedSum, allocated[i]);
        }

        long delta = total - allocatedSum;
        List<Integer> tailOrder = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            tailOrder.add(i);
        }
        tailOrder.sort(Comparator
                .<Integer>comparingLong(i -> rows.get(i).remainingRefundable().cents()).reversed()
                .thenComparingLong(i -> rows.get(i).orderItemId()));
        for (int idx : tailOrder) {
            if (delta == 0) {
                break;
            }
            long space = rows.get(idx).remainingRefundable().cents() - allocated[idx];
            long extra = Math.min(delta, space);
            allocated[idx] += extra;
            delta -= extra;
        }
        if (delta != 0) {
            throw new CommissionDomainException("order refund allocation failed to conserve total");
        }

        List<ItemRefundAllocation> allocations = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            if (allocated[i] > 0) {
                allocations.add(toAllocation(rows.get(i), allocated[i]));
            }
        }
        return allocations;
    }

    private ItemRefundAllocation toAllocation(OrderItemRefundableState state, long refund) {
        long cumulative = Math.addExact(state.alreadyRefundedAmount().cents(), refund);
        boolean fullyRefunded = cumulative == state.commissionableAmount().cents();
        return new ItemRefundAllocation(state.orderItemId(),
                Money.ofCents(refund),
                Money.ofCents(cumulative),
                fullyRefunded);
    }

    private static long mulDiv(long a, long b, long divisor) {
        return BigInteger.valueOf(a)
                .multiply(BigInteger.valueOf(b))
                .divide(BigInteger.valueOf(divisor))
                .longValueExact();
    }
}
