package com.ld.dms.settlement.api;

/**
 * 打款提交结果。
 */
public record PayoutSubmitResult(
        PayoutChannelOutcome outcome,
        String channelTradeNo,
        String failCode,
        String failMessage) {
}
