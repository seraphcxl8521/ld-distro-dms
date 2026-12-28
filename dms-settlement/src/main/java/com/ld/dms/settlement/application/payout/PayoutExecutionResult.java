package com.ld.dms.settlement.application.payout;

import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.WithdrawalStatus;

/**
 * 打款执行与状态收敛结果。
 */
public record PayoutExecutionResult(
        long withdrawalId,
        long payoutOrderId,
        String payoutNo,
        int attemptNo,
        PayoutOrderStatus payoutStatus,
        WithdrawalStatus withdrawalStatus,
        String channelTradeNo,
        String failCode,
        String failMessage) {
}
