package com.ld.dms.integration.api;

/**
 * 出站打款执行命令。
 */
public record PayoutExecuteCommand(
        long tenantId,
        String channelCode,
        String payoutNo,
        long amount,
        String payeeAccount,
        String payeeName,
        String remark) {
}
