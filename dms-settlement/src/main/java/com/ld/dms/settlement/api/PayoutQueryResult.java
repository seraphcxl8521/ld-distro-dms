package com.ld.dms.settlement.api;

/**
 * 打款查单结果。
 */
public record PayoutQueryResult(
        PayoutChannelOutcome outcome,
        String channelTradeNo,
        String failCode,
        String failMessage) {
}
