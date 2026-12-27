package com.ld.dms.distributor.application.portal;

/**
 * 分销商等级与晋升进度视图：required* 为下一等级晋升门槛（未配置或 <= 0 时为 null），
 * *Gap 为距门槛的差距（已达标为 0，未配置门槛时为 null）；无更高等级时 next* / required* / *Gap 均为 null。
 */
public record DistributorUpgradeProgressView(Long currentTierId,
                                             int currentTierLevel,
                                             String currentTierName,
                                             long settledSalesAmount,
                                             int settledOrderCount,
                                             int directActiveCount,
                                             Long nextTierId,
                                             String nextTierName,
                                             Integer nextTierLevel,
                                             Long requiredSettledSalesAmount,
                                             Integer requiredSettledOrderCount,
                                             Integer requiredDirectActiveCount,
                                             Long salesAmountGap,
                                             Integer orderCountGap,
                                             Integer directActiveCountGap) {
}
