package com.ld.dms.tenant.application.tenant;

/**
 * 更新当前租户业务规则配置命令（金额单位：分，费率单位：万分比）。
 */
public record UpdateTenantSettingCommand(boolean autoApproveDistributor,
                                         boolean selfPurchaseCommission,
                                         int settlementWindowDays,
                                         int maxCommissionDepth,
                                         long withdrawMinAmount,
                                         int withdrawFeeRateBps,
                                         long withdrawAutoApproveLimit) {
}
