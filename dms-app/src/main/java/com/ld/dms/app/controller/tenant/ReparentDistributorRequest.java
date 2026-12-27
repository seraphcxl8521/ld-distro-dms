package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReparentDistributorRequest(@NotNull(message = "新上级不能为空")
                                         @Min(value = 0, message = "新上级分销商 ID 非法") Long newParentId,
                                         String reason) {
}
