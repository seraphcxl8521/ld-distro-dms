package com.ld.dms.order.domain;

/**
 * 正向分销订单状态：PAID < SHIPPED < RECEIVED < SETTLED，CLOSED 为未结算全退终态。
 */
public enum OrderStatus {
    PAID,
    SHIPPED,
    RECEIVED,
    SETTLED,
    CLOSED
}
