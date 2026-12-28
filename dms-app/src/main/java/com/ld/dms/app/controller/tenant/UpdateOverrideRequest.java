package com.ld.dms.app.controller.tenant;

import com.ld.dms.commission.domain.OverrideScopeType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpdateOverrideRequest(@NotNull(message = "覆盖维度不能为空") OverrideScopeType scopeType,
                                    @NotBlank(message = "覆盖目标 ID 不能为空") String externalTargetId,
                                    @NotNull(message = "是否参与分润不能为空") Boolean participate,
                                    @Valid RuleConfigRequest overrideConfig) {
}
