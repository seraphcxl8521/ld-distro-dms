package com.ld.dms.commission.application.query;

/**
 * 分销商个人分润汇总视图：金额单位为分，计数为明细条数。
 */
public record DistributorCommissionSummaryView(long pendingAmount,
                                               long settledNetAmount,
                                               long totalReversedAmount,
                                               long pendingCount,
                                               long settledCount) {
}
