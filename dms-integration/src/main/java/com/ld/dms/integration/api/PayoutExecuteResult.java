package com.ld.dms.integration.api;

/**
 * 出站打款执行结果。
 */
public record PayoutExecuteResult(
        PayoutGatewayStatus status,
        String channelTradeNo,
        String failureCode,
        String failureReason,
        String rawResponseSanitized) {
}
