package com.ld.dms.integration.application.open;

/**
 * 开放回调统一响应视图：摘要随 int_callback_log.extra_json 缓存，幂等重放时原样回放。
 */
public record OpenCallbackResult(
        String eventId,
        String eventType,
        Long orderId,
        String orderNo,
        Long reverseOrderId,
        String reverseNo,
        String orderStatus,
        String reverseStatus,
        boolean idempotentReplay) {
}
