package com.ld.dms.app.controller.distributor;

import com.ld.dms.settlement.domain.PayoutChannel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record ApplyWithdrawalRequest(
        @NotNull(message = "提现金额不能为空") Long applyAmount,
        @NotNull(message = "打款渠道不能为空") PayoutChannel payoutChannel,
        @NotNull(message = "收款信息不能为空") @Valid PayeeInfoRequest payeeInfo) {

    public record PayeeInfoRequest(
            String openId,
            String account,
            String bankName,
            String cardNo,
            String realName,
            String accountName) {
    }
}
