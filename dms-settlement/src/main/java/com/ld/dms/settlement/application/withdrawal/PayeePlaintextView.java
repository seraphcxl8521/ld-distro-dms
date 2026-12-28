package com.ld.dms.settlement.application.withdrawal;

import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayoutChannel;

/**
 * 提现收款信息明文视图（仅用于强校验权限后的受控明文查看）。
 */
public record PayeePlaintextView(
        long withdrawalId,
        String withdrawNo,
        PayoutChannel payoutChannel,
        PayeeInfo payeeInfo) {
}
