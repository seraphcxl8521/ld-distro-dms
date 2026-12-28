package com.ld.dms.app.controller.distributor;

import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.WithdrawalStatus;

public record ApplyWithdrawalResponse(
        long withdrawalId,
        String withdrawNo,
        long applyAmount,
        long feeAmount,
        long actualAmount,
        WithdrawalStatus withdrawalStatus,
        PayoutOrderStatus payoutStatus,
        String payoutNo,
        int attemptNo,
        String channelTradeNo,
        String failCode,
        String failMessage) {
}
