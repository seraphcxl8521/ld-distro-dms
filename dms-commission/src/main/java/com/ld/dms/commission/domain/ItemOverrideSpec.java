package com.ld.dms.commission.domain;

/**
 * 订单行覆盖规格：SKU/类目目标、是否参与分润及覆盖规则（participate=false 时 overrideRule 可为 null）。
 */
public record ItemOverrideSpec(OverrideScopeType scopeType,
                               String externalTargetId,
                               boolean participate,
                               CommissionRuleSpec overrideRule) {
}
