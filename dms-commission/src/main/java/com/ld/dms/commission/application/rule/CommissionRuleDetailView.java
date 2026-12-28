package com.ld.dms.commission.application.rule;

import java.util.List;

/**
 * 分润规则详情视图：包含规则本身与全部未删除覆盖配置。
 */
public record CommissionRuleDetailView(CommissionRuleView rule, List<CommissionRuleOverrideView> overrides) {

    public CommissionRuleDetailView {
        overrides = overrides == null ? List.of() : List.copyOf(overrides);
    }
}
