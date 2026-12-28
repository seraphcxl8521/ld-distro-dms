package com.ld.dms.commission.application.event;

/**
 * 分润事件消费常量：消费者分组与幂等事件键统一收口，供订单创建/结算/冲正三类处理器复用。
 */
public final class CommissionEventConstants {

    public static final String GROUP_ORDER_CREATED = "CMS_ORDER_CREATED";
    public static final String GROUP_ORDER_SETTLED = "CMS_ORDER_SETTLED";
    public static final String GROUP_REVERSE_REFUNDED = "CMS_REVERSE_REFUNDED";

    private CommissionEventConstants() {
    }

    public static String orderCreatedKey(long orderId) {
        return "ORDER_CREATED:" + orderId;
    }

    public static String orderSettledKey(long orderId) {
        return "ORDER_SETTLED:" + orderId;
    }

    public static String reverseRefundedKey(long reverseOrderId) {
        return "REVERSE_REFUNDED:" + reverseOrderId;
    }
}
