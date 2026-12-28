package com.ld.dms.commission.application.rule;

import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;

/**
 * 更新主分润规则命令：整体覆盖名称、策略与配置，版本号由服务递增。
 */
public record UpdateRuleCommand(String ruleName,
                                CommissionStrategyType strategyType,
                                RuleConfigPayload ruleConfig) {
}
