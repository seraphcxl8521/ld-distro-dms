package com.ld.dms.app.controller.tenant;

import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;

import java.util.Map;

public record RuleConfigRequest(CommissionStrategyType strategyType,
                                CalculationMode calculationMode,
                                Map<Integer, Integer> levelRates,
                                Map<Integer, Integer> tierDiffRates,
                                Map<Integer, Long> levelFixedPerUnit,
                                Map<Integer, Long> tierDiffFixedPerUnit) {

    RuleConfigPayload toPayload() {
        return new RuleConfigPayload(strategyType, calculationMode, levelRates, tierDiffRates,
                levelFixedPerUnit, tierDiffFixedPerUnit);
    }
}
