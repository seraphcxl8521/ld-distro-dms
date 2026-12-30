package com.ld.dms.settlement.api;

/**
 * 租户结算工作台概览计数（只读）：欠款账户、待审批提现、失败与滞留 PAYING 打款执行单。
 */
public record SettlementOverviewStats(long arrearsAccountCount,
                                      long pendingWithdrawCount,
                                      long failedPayoutCount,
                                      long stuckPayingPayoutCount) {
}
