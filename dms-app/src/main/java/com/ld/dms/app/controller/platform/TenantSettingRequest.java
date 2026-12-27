package com.ld.dms.app.controller.platform;

import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.UpdateTenantSettingCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 租户业务规则配置请求（全量覆盖）：金额单位分，费率单位万分比，取值范围由服务层领域校验器裁决。
 */
public record TenantSettingRequest(
        @NotNull(message = "autoApproveDistributor 不能为空") Boolean autoApproveDistributor,
        @NotNull(message = "selfPurchaseCommission 不能为空") Boolean selfPurchaseCommission,
        @NotNull(message = "settlementWindowDays 不能为空") Integer settlementWindowDays,
        @NotNull(message = "maxCommissionDepth 不能为空") Integer maxCommissionDepth,
        @NotNull(message = "withdrawMinAmount 不能为空") Long withdrawMinAmount,
        @NotNull(message = "withdrawFeeRateBps 不能为空") Integer withdrawFeeRateBps,
        @NotNull(message = "withdrawAutoApproveLimit 不能为空") Long withdrawAutoApproveLimit) {

    public TenantSettingSnapshot toSnapshot() {
        return new TenantSettingSnapshot(0L, autoApproveDistributor, selfPurchaseCommission,
                settlementWindowDays, maxCommissionDepth, withdrawMinAmount, withdrawFeeRateBps,
                withdrawAutoApproveLimit);
    }

    public UpdateTenantSettingCommand toCommand() {
        return new UpdateTenantSettingCommand(autoApproveDistributor, selfPurchaseCommission,
                settlementWindowDays, maxCommissionDepth, withdrawMinAmount, withdrawFeeRateBps,
                withdrawAutoApproveLimit);
    }
}
