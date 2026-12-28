package com.ld.dms.integration.api;

/**
 * 出站打款查单命令。
 */
public record PayoutQueryCommand(
        long tenantId,
        String channelCode,
        String payoutNo,
        String channelTradeNo) {
}
