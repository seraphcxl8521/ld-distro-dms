package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.util.Map;

/**
 * 规则合法性与单订单行理论最大总佣金率封顶校验器（无状态纯领域服务）。
 */
public class CommissionRuleValidator {

    private static final int HARD_MAX_TOTAL_RATE_BPS = 10000;

    public void validate(CommissionRuleSpec rule, TenantCommissionPolicy policy) {
        if (rule == null) {
            throw new CommissionDomainException("rule must not be null");
        }
        if (policy == null) {
            throw new CommissionDomainException("policy must not be null");
        }
        if (rule.strategyType() == null) {
            throw new CommissionDomainException("strategyType must not be null");
        }
        if (rule.mode() == null) {
            throw new CommissionDomainException("mode must not be null");
        }
        if (rule.mode() == CalculationMode.RATE_BPS) {
            validateRateMode(rule, policy);
        } else {
            validateFixedMode(rule, policy);
        }
    }

    public void validateOverride(ItemOverrideSpec override, TenantCommissionPolicy policy) {
        if (override == null) {
            throw new CommissionDomainException("override must not be null");
        }
        if (override.scopeType() == null) {
            throw new CommissionDomainException("override scopeType must not be null");
        }
        if (override.externalTargetId() == null || override.externalTargetId().isBlank()) {
            throw new CommissionDomainException("override externalTargetId must not be blank");
        }
        if (!override.participate()) {
            return;
        }
        if (override.overrideRule() == null) {
            throw new CommissionDomainException("overrideRule must not be null when participate=true");
        }
        validate(override.overrideRule(), policy);
    }

    private void validateRateMode(CommissionRuleSpec rule, TenantCommissionPolicy policy) {
        validateRateMap(rule.levelRates(), "levelRates");
        validateRateMap(rule.tierDiffRates(), "tierDiffRates");

        long multiLevelSum = sumEffectiveLevelRates(rule.levelRates(), policy.maxCommissionDepth());
        boolean hasPositiveMultiLevel = hasPositiveEffectiveLevelRate(rule.levelRates(), policy.maxCommissionDepth());
        long tierMax = maxTierRate(rule.tierDiffRates());
        boolean hasPositiveTier = tierMax > 0;

        long theoreticalMax;
        switch (rule.strategyType()) {
            case MULTI_LEVEL_RATE -> {
                if (!hasPositiveMultiLevel) {
                    throw new CommissionDomainException(
                            "MULTI_LEVEL_RATE requires at least one positive level rate within maxCommissionDepth="
                                    + policy.maxCommissionDepth());
                }
                theoreticalMax = multiLevelSum;
            }
            case TIER_DIFF -> {
                if (!hasPositiveTier) {
                    throw new CommissionDomainException("TIER_DIFF requires at least one positive tier diff rate");
                }
                theoreticalMax = tierMax;
            }
            case HYBRID -> {
                if (!hasPositiveMultiLevel) {
                    throw new CommissionDomainException(
                            "HYBRID requires at least one positive level rate within maxCommissionDepth="
                                    + policy.maxCommissionDepth());
                }
                if (!hasPositiveTier) {
                    throw new CommissionDomainException("HYBRID requires at least one positive tier diff rate");
                }
                theoreticalMax = multiLevelSum + tierMax;
            }
            default -> throw new CommissionDomainException("unsupported strategyType: " + rule.strategyType());
        }

        if (theoreticalMax >= HARD_MAX_TOTAL_RATE_BPS) {
            throw new CommissionDomainException(
                    "theoretical max total rateBps " + theoreticalMax + " must be < " + HARD_MAX_TOTAL_RATE_BPS);
        }
        if (theoreticalMax > policy.maxTotalRateBps().value()) {
            throw new CommissionDomainException(
                    "theoretical max total rateBps " + theoreticalMax + " exceeds tenant cap "
                            + policy.maxTotalRateBps().value());
        }
    }

    private void validateRateMap(Map<Integer, RateBps> rates, String name) {
        for (Map.Entry<Integer, RateBps> entry : rates.entrySet()) {
            if (entry.getKey() == null || entry.getKey() < 1) {
                throw new CommissionDomainException(name + " key must be >= 1, got " + entry.getKey());
            }
            if (entry.getValue() == null) {
                throw new CommissionDomainException(name + " value must not be null for key " + entry.getKey());
            }
        }
    }

    private long sumEffectiveLevelRates(Map<Integer, RateBps> levelRates, int maxDepth) {
        long sum = 0;
        for (int depth = 1; depth <= maxDepth; depth++) {
            RateBps rate = levelRates.get(depth);
            if (rate != null) {
                sum += rate.value();
            }
        }
        return sum;
    }

    private boolean hasPositiveEffectiveLevelRate(Map<Integer, RateBps> levelRates, int maxDepth) {
        for (int depth = 1; depth <= maxDepth; depth++) {
            RateBps rate = levelRates.get(depth);
            if (rate != null && rate.value() > 0) {
                return true;
            }
        }
        return false;
    }

    private long maxTierRate(Map<Integer, RateBps> tierDiffRates) {
        long max = 0;
        for (RateBps rate : tierDiffRates.values()) {
            max = Math.max(max, rate.value());
        }
        return max;
    }

    private void validateFixedMode(CommissionRuleSpec rule, TenantCommissionPolicy policy) {
        validateFixedMap(rule.levelFixedPerUnit(), "levelFixedPerUnit");
        validateFixedMap(rule.tierDiffFixedPerUnit(), "tierDiffFixedPerUnit");

        boolean hasPositiveLevel = hasPositiveEffectiveLevelFixed(
                rule.levelFixedPerUnit(), policy.maxCommissionDepth());
        boolean hasPositiveTier = hasPositiveFixed(rule.tierDiffFixedPerUnit());

        switch (rule.strategyType()) {
            case MULTI_LEVEL_RATE -> {
                if (!hasPositiveLevel) {
                    throw new CommissionDomainException(
                            "MULTI_LEVEL_RATE requires at least one positive level fixed amount within maxCommissionDepth="
                                    + policy.maxCommissionDepth());
                }
            }
            case TIER_DIFF -> {
                if (!hasPositiveTier) {
                    throw new CommissionDomainException("TIER_DIFF requires at least one positive tier diff fixed amount");
                }
            }
            case HYBRID -> {
                if (!hasPositiveLevel) {
                    throw new CommissionDomainException(
                            "HYBRID requires at least one positive level fixed amount within maxCommissionDepth="
                                    + policy.maxCommissionDepth());
                }
                if (!hasPositiveTier) {
                    throw new CommissionDomainException("HYBRID requires at least one positive tier diff fixed amount");
                }
            }
            default -> throw new CommissionDomainException("unsupported strategyType: " + rule.strategyType());
        }
    }

    private void validateFixedMap(Map<Integer, Money> amounts, String name) {
        for (Map.Entry<Integer, Money> entry : amounts.entrySet()) {
            if (entry.getKey() == null || entry.getKey() < 1) {
                throw new CommissionDomainException(name + " key must be >= 1, got " + entry.getKey());
            }
            Money amount = entry.getValue();
            if (amount == null) {
                throw new CommissionDomainException(name + " value must not be null for key " + entry.getKey());
            }
            if (amount.isNegative()) {
                throw new CommissionDomainException(
                        name + " value must not be negative for key " + entry.getKey() + ", got " + amount.cents());
            }
        }
    }

    private boolean hasPositiveEffectiveLevelFixed(Map<Integer, Money> amounts, int maxDepth) {
        for (int depth = 1; depth <= maxDepth; depth++) {
            Money amount = amounts.get(depth);
            if (amount != null && amount.cents() > 0) {
                return true;
            }
        }
        return false;
    }

    private boolean hasPositiveFixed(Map<Integer, Money> amounts) {
        for (Money amount : amounts.values()) {
            if (amount.cents() > 0) {
                return true;
            }
        }
        return false;
    }
}
