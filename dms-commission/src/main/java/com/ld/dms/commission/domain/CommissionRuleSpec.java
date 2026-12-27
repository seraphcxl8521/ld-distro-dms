package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.util.Map;

/**
 * 分润规则规格：策略类型、计算模式与各层级/极差配置，集合防御性拷贝为不可变 Map。
 */
public record CommissionRuleSpec(long ruleId,
                                 CommissionStrategyType strategyType,
                                 CalculationMode mode,
                                 Map<Integer, RateBps> levelRates,
                                 Map<Integer, RateBps> tierDiffRates,
                                 Map<Integer, Money> levelFixedPerUnit,
                                 Map<Integer, Money> tierDiffFixedPerUnit) {

    public CommissionRuleSpec {
        levelRates = levelRates == null ? Map.of() : Map.copyOf(levelRates);
        tierDiffRates = tierDiffRates == null ? Map.of() : Map.copyOf(tierDiffRates);
        levelFixedPerUnit = levelFixedPerUnit == null ? Map.of() : Map.copyOf(levelFixedPerUnit);
        tierDiffFixedPerUnit = tierDiffFixedPerUnit == null ? Map.of() : Map.copyOf(tierDiffFixedPerUnit);
    }
}
