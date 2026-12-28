package com.ld.dms.app.controller.tenant;

import com.ld.dms.commission.domain.CommissionStrategyType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpdateRuleRequest(@NotBlank(message = "规则名称不能为空") String ruleName,
                                @NotNull(message = "分润策略不能为空") CommissionStrategyType strategyType,
                                @NotNull(message = "规则配置不能为空") @Valid RuleConfigRequest ruleConfig) {
}
