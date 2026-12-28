package com.ld.dms.commission.infrastructure.codec;

import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionStrategyType;

import java.util.Map;

/**
 * cms_rule / cms_rule_item_override 配置 JSON 强类型载荷，Map key 为层级深度或等级序号。
 */
public record RuleConfigPayload(CommissionStrategyType strategyType,
                                CalculationMode calculationMode,
                                Map<Integer, Integer> levelRates,
                                Map<Integer, Integer> tierDiffRates,
                                Map<Integer, Long> levelFixedPerUnit,
                                Map<Integer, Long> tierDiffFixedPerUnit) {

    public RuleConfigPayload {
        levelRates = levelRates == null ? Map.of() : Map.copyOf(levelRates);
        tierDiffRates = tierDiffRates == null ? Map.of() : Map.copyOf(tierDiffRates);
        levelFixedPerUnit = levelFixedPerUnit == null ? Map.of() : Map.copyOf(levelFixedPerUnit);
        tierDiffFixedPerUnit = tierDiffFixedPerUnit == null ? Map.of() : Map.copyOf(tierDiffFixedPerUnit);
    }
}
