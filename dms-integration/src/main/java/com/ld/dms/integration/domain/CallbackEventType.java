package com.ld.dms.integration.domain;

/**
 * 外部回调事件类型。
 */
public enum CallbackEventType {
    ORDER_PAID,
    ORDER_SHIPPED,
    ORDER_RECEIVED,
    ORDER_COMPLETED,
    REVERSE_APPLIED,
    REVERSE_REFUNDED,
    REVERSE_CLOSED
}
