package com.ld.dms.integration.api;

/**
 * 出站打款查单结果。
 */
public record PayoutQueryResult(
        PayoutGatewayStatus status,
        String channelTradeNo,
        String failureCode,
        String failureReason,
        String rawResponseSanitized) {
}
