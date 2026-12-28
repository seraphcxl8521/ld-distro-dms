package com.ld.dms.commission.application.event;

import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.ItemOverrideSpec;

import java.util.List;

/**
 * 租户当前生效默认规则快照：主规则规格与全量 SKU/类目覆盖规格。
 */
public record ActiveRuleSnapshot(long ruleId,
                                 CommissionRuleSpec defaultRule,
                                 List<ItemOverrideSpec> overrides) {

    public ActiveRuleSnapshot {
        overrides = overrides == null ? List.of() : List.copyOf(overrides);
    }
}
