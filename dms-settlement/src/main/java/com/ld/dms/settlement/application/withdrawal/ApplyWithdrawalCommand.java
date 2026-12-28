package com.ld.dms.settlement.application.withdrawal;

import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayoutChannel;

/**
 * 分销商发起提现申请命令。
 */
public record ApplyWithdrawalCommand(
        long tenantId,
        long distributorId,
        long applyAmount,
        PayoutChannel payoutChannel,
        PayeeInfo payeeInfo) {
}
