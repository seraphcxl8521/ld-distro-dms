package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.NotNull;

public record UpdateSettingRequest(@NotNull(message = "自动审核开关不能为空") Boolean autoApproveDistributor,
                                   @NotNull(message = "自购分润开关不能为空") Boolean selfPurchaseCommission,
                                   @NotNull(message = "售后期天数不能为空") Integer settlementWindowDays,
                                   @NotNull(message = "最大分佣层级不能为空") Integer maxCommissionDepth,
                                   @NotNull(message = "最低提现金额不能为空") Long withdrawMinAmount,
                                   @NotNull(message = "提现手续费率不能为空") Integer withdrawFeeRateBps,
                                   @NotNull(message = "提现自动审批上限不能为空") Long withdrawAutoApproveLimit) {
}
