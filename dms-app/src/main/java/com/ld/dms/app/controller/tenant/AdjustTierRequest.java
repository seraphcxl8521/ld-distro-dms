package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.NotNull;

public record AdjustTierRequest(@NotNull(message = "目标等级不能为空") Long targetTierId,
                                String reason) {
}
