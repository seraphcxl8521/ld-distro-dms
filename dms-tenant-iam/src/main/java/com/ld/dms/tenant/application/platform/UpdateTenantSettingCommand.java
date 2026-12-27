package com.ld.dms.tenant.application.platform;

/**
 * 更新租户业务规则配置命令（全量覆盖）。
 */
public record UpdateTenantSettingCommand(boolean autoApproveDistributor,
                                         boolean selfPurchaseCommission,
                                         int settlementWindowDays,
                                         int maxCommissionDepth,
                                         long withdrawMinAmount,
                                         int withdrawFeeRateBps,
                                         long withdrawAutoApproveLimit) {
}
