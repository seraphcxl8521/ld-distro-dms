package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.util.Map;
import java.util.Objects;

/**
 * 退款输入：支持行级退款明细 Map<orderItemId, refund> 或整单无明细退款总额两种形态。
 */
public record OrderRefundInput(long reverseOrderId,
                               long orderId,
                               Map<Long, Money> itemRefunds,
                               Money orderRefundTotal) {

    public OrderRefundInput {
        itemRefunds = itemRefunds == null ? Map.of() : Map.copyOf(itemRefunds);
    }

    public static OrderRefundInput forItems(long reverseOrderId, long orderId, Map<Long, Money> itemRefunds) {
        Objects.requireNonNull(itemRefunds, "itemRefunds");
        return new OrderRefundInput(reverseOrderId, orderId, itemRefunds, null);
    }

    public static OrderRefundInput forOrderTotal(long reverseOrderId, long orderId, Money orderRefundTotal) {
        Objects.requireNonNull(orderRefundTotal, "orderRefundTotal");
        return new OrderRefundInput(reverseOrderId, orderId, Map.of(), orderRefundTotal);
    }

    public boolean isOrderLevelRefund() {
        return orderRefundTotal != null && itemRefunds.isEmpty();
    }
}
