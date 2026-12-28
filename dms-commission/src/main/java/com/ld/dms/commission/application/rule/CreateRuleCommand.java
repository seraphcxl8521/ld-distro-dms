package com.ld.dms.commission.application.rule;

import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;

/**
 * 创建主分润规则命令：主规则仅允许 RATE_BPS 模式；status 为空默认 INACTIVE。
 */
public record CreateRuleCommand(String ruleName,
                                CommissionStrategyType strategyType,
                                RuleConfigPayload ruleConfig,
                                RuleStatus status,
                                boolean isDefault) {
}
