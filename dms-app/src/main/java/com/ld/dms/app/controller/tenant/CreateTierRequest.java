package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateTierRequest(@NotBlank(message = "等级编码不能为空") String tierCode,
                                @NotBlank(message = "等级名称不能为空") String tierName,
                                @NotNull(message = "等级数值不能为空") @Min(value = 1, message = "等级数值必须大于等于 1") Integer tierLevel,
                                String upgradeRule) {
}
