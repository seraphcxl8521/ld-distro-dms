package com.ld.dms.commission.application.rule;

import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;

/**
 * 新增 SKU/类目覆盖命令：participate=false 时 overrideConfig 可为空。
 */
public record CreateOverrideCommand(OverrideScopeType scopeType,
                                    String externalTargetId,
                                    boolean participate,
                                    RuleConfigPayload overrideConfig) {
}
