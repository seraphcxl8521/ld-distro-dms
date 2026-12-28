package com.ld.dms.commission.application.rule;

import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;

import java.time.LocalDateTime;

/**
 * 分润规则列表视图。
 */
public record CommissionRuleView(long id,
                                 String ruleName,
                                 int version,
                                 CommissionStrategyType strategyType,
                                 RuleConfigPayload ruleConfig,
                                 boolean isDefault,
                                 RuleStatus status,
                                 LocalDateTime createdAt,
                                 LocalDateTime updatedAt) {
}
