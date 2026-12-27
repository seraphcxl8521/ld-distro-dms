package com.ld.dms.tenant.api;

/**
 * 租户业务规则配置快照（金额单位：分，费率单位：万分比）。
 */
public record TenantSettingSnapshot(long tenantId,
                                    boolean autoApproveDistributor,
                                    boolean selfPurchaseCommission,
                                    int settlementWindowDays,
                                    int maxCommissionDepth,
                                    long withdrawMinAmount,
                                    int withdrawFeeRateBps,
                                    long withdrawAutoApproveLimit) {
}
