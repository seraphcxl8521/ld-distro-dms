package com.ld.dms.commission.application.rule;

import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;

import java.time.LocalDateTime;

/**
 * 规则覆盖配置视图。
 */
public record CommissionRuleOverrideView(long id,
                                         long ruleId,
                                         OverrideScopeType scopeType,
                                         String externalTargetId,
                                         boolean participate,
                                         RuleConfigPayload overrideConfig,
                                         LocalDateTime createdAt,
                                         LocalDateTime updatedAt) {
}
