package com.ld.dms.integration.api;

/**
 * 开放回调鉴权上下文主体：验签通过后绑定，供后续处理链路权威取值。
 */
public record OpenCallbackPrincipal(
        long tenantId,
        long channelId,
        String channelCode,
        String appKey,
        String eventId,
        String nonce,
        long timestampEpochSec) {
}
