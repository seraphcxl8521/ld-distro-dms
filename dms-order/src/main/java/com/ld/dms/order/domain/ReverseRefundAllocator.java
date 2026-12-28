package com.ld.dms.order.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 逆向退款分摊器：无行明细整单退款按 007 第 4.4 节确定性算法分摊（rem_i 降序 + orderItemId 升序补尾差），
 * 带行明细退款逐行校验可退金额与可退数量。纯领域无状态，零浮点运算。
 */
public final class ReverseRefundAllocator {

    private ReverseRefundAllocator() {
    }

    public record RefundableItem(long orderItemId, long commissionableAmount, long alreadyRefundedAmount) {
    }

    public record AllocatedItemRefund(long orderItemId,
                                      long refundAmount,
                                      int refundQuantity,
                                      long cumRefundedAmount,
                                      long itemCommissionableAmount) {
    }

    public record RequestedItemRefund(long orderItemId, long refundAmount, int refundQuantity) {
    }

    /**
     * 无行明细整单退款分摊：仅分摊到剩余可退额 rem_i > 0 的订单行，refundQuantity 固定为 0。
     */
    public static List<AllocatedItemRefund> allocateWholeOrder(long totalRefundAmount,
                                                               List<RefundableItem> items) {
        if (totalRefundAmount <= 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "退款金额必须大于 0");
        }
        if (items == null) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单行不能为空");
        }

        List<RefundableItem> candidates = new ArrayList<>();
        BigInteger totalRemaining = BigInteger.ZERO;
        for (RefundableItem item : items) {
            long remaining = remainingOf(item);
            if (remaining > 0) {
                candidates.add(item);
                totalRemaining = totalRemaining.add(BigInteger.valueOf(remaining));
            }
        }
        BigInteger bigTotal = BigInteger.valueOf(totalRefundAmount);
        if (bigTotal.compareTo(totalRemaining) > 0) {
            throw new BusinessException(ErrorCode.REVERSE_AMOUNT_EXCEEDED, "退款金额超出剩余可退总额");
        }

        candidates.sort(Comparator.comparingLong(RefundableItem::orderItemId));
        int n = candidates.size();
        long[] allocated = new long[n];
        long allocatedSum = 0;
        for (int i = 0; i < n; i++) {
            long remaining = remainingOf(candidates.get(i));
            allocated[i] = bigTotal.multiply(BigInteger.valueOf(remaining))
                    .divide(totalRemaining).longValueExact();
            allocatedSum = Math.addExact(allocatedSum, allocated[i]);
        }

        long delta = totalRefundAmount - allocatedSum;
        List<Integer> tailOrder = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            tailOrder.add(i);
        }
        tailOrder.sort(Comparator
                .<Integer>comparingLong(i -> remainingOf(candidates.get(i))).reversed()
                .thenComparingLong(i -> candidates.get(i).orderItemId()));
        for (int idx : tailOrder) {
            if (delta == 0) {
                break;
            }
            long space = remainingOf(candidates.get(idx)) - allocated[idx];
            long extra = Math.min(delta, space);
            allocated[idx] += extra;
            delta -= extra;
        }
        if (delta != 0) {
            throw new IllegalStateException("reverse refund allocation failed to conserve total");
        }

        List<AllocatedItemRefund> result = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            if (allocated[i] > 0) {
                RefundableItem item = candidates.get(i);
                result.add(new AllocatedItemRefund(item.orderItemId(),
                        allocated[i],
                        0,
                        Math.addExact(item.alreadyRefundedAmount(), allocated[i]),
                        item.commissionableAmount()));
            }
        }
        return result;
    }

    /**
     * 带行明细退款校验与分摊（仅按 RefundableItem 校验金额）：明细不能重复，每行退款额不超过剩余可退额，合计等于整单退款额。
     */
    public static List<AllocatedItemRefund> allocateWithItemDetails(long totalRefundAmount,
                                                                    List<RefundableItem> items,
                                                                    List<RequestedItemRefund> requested) {
        return allocateWithItemDetails(totalRefundAmount, items, requested, null);
    }

    /**
     * 带行明细退款校验与分摊（校验金额与数量）：每行退款数量不超过 quantity - refundedQuantity。
     */
    public static List<AllocatedItemRefund> allocateWithOrderItems(long totalRefundAmount,
                                                                   List<OrderItemEntity> items,
                                                                   List<RequestedItemRefund> requested) {
        if (items == null) {
            return allocateWithItemDetails(totalRefundAmount, null, requested, null);
        }
        Map<Long, Integer> remainingQuantity = new HashMap<>();
        for (OrderItemEntity item : items) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            int refundedQuantity = item.getRefundedQuantity() == null ? 0 : item.getRefundedQuantity();
            remainingQuantity.put(item.getId(), quantity - refundedQuantity);
        }
        return allocateWithItemDetails(totalRefundAmount, fromOrderItems(items), requested, remainingQuantity);
    }

    private static List<AllocatedItemRefund> allocateWithItemDetails(long totalRefundAmount,
                                                                     List<RefundableItem> items,
                                                                     List<RequestedItemRefund> requested,
                                                                     Map<Long, Integer> remainingQuantity) {
        if (totalRefundAmount <= 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "退款金额必须大于 0");
        }
        if (items == null || requested == null || requested.isEmpty()) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "退款行明细不能为空");
        }

        Map<Long, RefundableItem> itemsById = new HashMap<>();
        for (RefundableItem item : items) {
            itemsById.put(item.orderItemId(), item);
        }

        Set<Long> seen = new HashSet<>();
        long sumRefund = 0;
        List<AllocatedItemRefund> result = new ArrayList<>(requested.size());
        for (RequestedItemRefund request : requested) {
            long orderItemId = request.orderItemId();
            if (!seen.add(orderItemId)) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "退款明细存在重复订单行: " + orderItemId);
            }
            RefundableItem item = itemsById.get(orderItemId);
            if (item == null) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "退款明细包含未知订单行: " + orderItemId);
            }
            if (request.refundAmount() <= 0) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "订单行退款金额必须大于 0: " + orderItemId);
            }
            if (request.refundQuantity() < 0
                    || (remainingQuantity != null
                        && request.refundQuantity() > remainingQuantity.getOrDefault(orderItemId, 0))) {
                throw new BusinessException(ErrorCode.REVERSE_QUANTITY_EXCEEDED,
                        "退货数量超出订单行剩余可退数量: " + orderItemId);
            }
            if (request.refundAmount() > remainingOf(item)) {
                throw new BusinessException(ErrorCode.REVERSE_AMOUNT_EXCEEDED,
                        "订单行退款金额超出剩余可退额: " + orderItemId);
            }
            sumRefund = Math.addExact(sumRefund, request.refundAmount());
            result.add(new AllocatedItemRefund(orderItemId,
                    request.refundAmount(),
                    request.refundQuantity(),
                    Math.addExact(item.alreadyRefundedAmount(), request.refundAmount()),
                    item.commissionableAmount()));
        }
        if (sumRefund != totalRefundAmount) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                    "订单行退款金额合计与整单退款金额不一致");
        }
        return result;
    }

    public static List<RefundableItem> fromOrderItems(List<OrderItemEntity> items) {
        List<RefundableItem> result = new ArrayList<>(items.size());
        for (OrderItemEntity item : items) {
            result.add(new RefundableItem(item.getId(),
                    item.getCommissionableAmount() == null ? 0L : item.getCommissionableAmount(),
                    item.getRefundedAmount() == null ? 0L : item.getRefundedAmount()));
        }
        return result;
    }

    private static long remainingOf(RefundableItem item) {
        return item.commissionableAmount() - item.alreadyRefundedAmount();
    }
}
