package com.ld.dms.settlement.api;

import com.ld.dms.settlement.domain.PayoutChannel;

/**
 * 打款提交命令（收款信息为调用时解密的明文 JSON，仅在内存与通道报文间流转）。
 */
public record PayoutSubmitCommand(
        long tenantId,
        String payoutNo,
        PayoutChannel channel,
        long amount,
        String payeeInfo) {
}
