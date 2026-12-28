package com.ld.dms.settlement.application.query;

import java.util.List;

/**
 * 提现申请单详情视图：摘要加按 attemptNo 升序排列的打款尝试列表。
 */
public record WithdrawalDetailView(WithdrawalSummaryView withdrawal,
                                   List<PayoutOrderView> payoutAttempts) {

    public WithdrawalDetailView {
        payoutAttempts = payoutAttempts == null ? List.of() : List.copyOf(payoutAttempts);
    }
}
