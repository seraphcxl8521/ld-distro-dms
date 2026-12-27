package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 正向分润计算器：自购起点 -> 深度截断 -> 覆盖匹配 -> 多级/极差算佣 -> 固定金额封顶截断。
 */
public final class CommissionCalculator {

    public CommissionCalculationResult calculate(OrderItemCommissionInput input,
                                                 CommissionRuleSpec defaultRule,
                                                 List<ItemOverrideSpec> overrides) {
        if (input == null) {
            throw new CommissionDomainException("input must not be null");
        }
        if (defaultRule == null) {
            throw new CommissionDomainException("defaultRule must not be null");
        }
        if (input.quantity() < 1) {
            throw new CommissionDomainException("quantity must be >= 1, got " + input.quantity());
        }
        if (input.commissionableAmount().isNegative()) {
            throw new CommissionDomainException("commissionableAmount must not be negative");
        }
        if (input.commissionableAmount().isZero()) {
            return new CommissionCalculationResult(List.of());
        }

        List<AttributionChainNode> chain = effectiveChain(input);
        if (chain.isEmpty()) {
            return new CommissionCalculationResult(List.of());
        }

        Optional<CommissionRuleSpec> resolved = resolveRule(input, defaultRule, overrides);
        if (resolved.isEmpty()) {
            return new CommissionCalculationResult(List.of());
        }
        CommissionRuleSpec rule = resolved.get();

        List<Candidate> candidates = new ArrayList<>();
        CommissionStrategyType strategy = rule.strategyType();
        if (strategy == CommissionStrategyType.MULTI_LEVEL_RATE || strategy == CommissionStrategyType.HYBRID) {
            appendMultiLevel(input, rule, chain, candidates);
        }
        if (strategy == CommissionStrategyType.TIER_DIFF || strategy == CommissionStrategyType.HYBRID) {
            appendTierDiff(input, rule, chain, candidates);
        }

        List<CommissionLine> lines = new ArrayList<>();
        if (rule.mode() == CalculationMode.RATE_BPS) {
            for (Candidate candidate : candidates) {
                lines.add(toLine(input, rule.mode(), candidate, candidate.rawCents()));
            }
        } else {
            long remainingCap = input.commissionableAmount().cents();
            for (Candidate candidate : candidates) {
                if (remainingCap == 0) {
                    break;
                }
                long actual = Math.min(candidate.rawCents(), remainingCap);
                remainingCap -= actual;
                if (actual > 0) {
                    lines.add(toLine(input, rule.mode(), candidate, actual));
                }
            }
        }
        return new CommissionCalculationResult(lines);
    }

    private static List<AttributionChainNode> effectiveChain(OrderItemCommissionInput input) {
        boolean skipSelf = input.selfPurchase() && !input.policy().selfPurchaseEnabled();
        int start = skipSelf ? 1 : 0;
        List<AttributionChainNode> chain = input.attributionChain();
        if (start >= chain.size()) {
            return List.of();
        }
        int end = Math.min(chain.size(), start + input.policy().maxCommissionDepth());
        return chain.subList(start, end);
    }

    private static Optional<CommissionRuleSpec> resolveRule(OrderItemCommissionInput input,
                                                            CommissionRuleSpec defaultRule,
                                                            List<ItemOverrideSpec> overrides) {
        ItemOverrideSpec matched = null;
        if (overrides != null) {
            for (ItemOverrideSpec override : overrides) {
                if (override != null
                        && override.scopeType() == OverrideScopeType.SKU
                        && matches(override.externalTargetId(), input.externalSkuId())) {
                    matched = override;
                    break;
                }
            }
            if (matched == null) {
                for (ItemOverrideSpec override : overrides) {
                    if (override != null
                            && override.scopeType() == OverrideScopeType.CATEGORY
                            && matches(override.externalTargetId(), input.externalCategoryId())) {
                        matched = override;
                        break;
                    }
                }
            }
        }
        if (matched == null) {
            return Optional.of(defaultRule);
        }
        if (!matched.participate()) {
            return Optional.empty();
        }
        if (matched.overrideRule() == null) {
            throw new CommissionDomainException("overrideRule must not be null when participate is true");
        }
        return Optional.of(matched.overrideRule());
    }

    private static boolean matches(String targetId, String value) {
        return targetId != null && targetId.equals(value);
    }

    private static void appendMultiLevel(OrderItemCommissionInput input,
                                         CommissionRuleSpec rule,
                                         List<AttributionChainNode> chain,
                                         List<Candidate> candidates) {
        Money base = input.commissionableAmount();
        for (int i = 0; i < chain.size(); i++) {
            int depth = i + 1;
            CommissionType type = depth == 1 ? CommissionType.DIRECT : CommissionType.INDIRECT;
            RateBps rate;
            long rawCents;
            if (rule.mode() == CalculationMode.RATE_BPS) {
                rate = rule.levelRates().getOrDefault(depth, RateBps.ZERO);
                rawCents = rate.applyFloor(base).cents();
            } else {
                rate = RateBps.ZERO;
                Money unit = rule.levelFixedPerUnit().getOrDefault(depth, Money.ZERO);
                if (unit.isNegative()) {
                    throw new CommissionDomainException(
                            "levelFixedPerUnit must not be negative for depth " + depth + ", got " + unit.cents());
                }
                rawCents = Math.multiplyExact(unit.cents(), input.quantity());
            }
            if (rawCents > 0) {
                candidates.add(new Candidate(chain.get(i).distributorId(), type, depth, rate, rawCents));
            }
        }
    }

    private static void appendTierDiff(OrderItemCommissionInput input,
                                       CommissionRuleSpec rule,
                                       List<AttributionChainNode> chain,
                                       List<Candidate> candidates) {
        Money base = input.commissionableAmount();
        long maxAllocated = 0L;
        for (int i = 0; i < chain.size(); i++) {
            AttributionChainNode node = chain.get(i);
            int depth = i + 1;
            if (rule.mode() == CalculationMode.RATE_BPS) {
                RateBps nodeRate = rule.tierDiffRates().getOrDefault(node.tierLevel(), RateBps.ZERO);
                if (nodeRate.value() > maxAllocated) {
                    RateBps diffRate = RateBps.of((int) (nodeRate.value() - maxAllocated));
                    maxAllocated = nodeRate.value();
                    long rawCents = diffRate.applyFloor(base).cents();
                    if (rawCents > 0) {
                        candidates.add(new Candidate(node.distributorId(), CommissionType.TIER_DIFF, depth, diffRate, rawCents));
                    }
                }
            } else {
                Money unit = rule.tierDiffFixedPerUnit().getOrDefault(node.tierLevel(), Money.ZERO);
                if (unit.isNegative()) {
                    throw new CommissionDomainException(
                            "tierDiffFixedPerUnit must not be negative for tierLevel " + node.tierLevel()
                                    + ", got " + unit.cents());
                }
                long nodeCents = unit.cents();
                if (nodeCents > maxAllocated) {
                    long diffCents = nodeCents - maxAllocated;
                    maxAllocated = nodeCents;
                    long rawCents = Math.multiplyExact(diffCents, input.quantity());
                    if (rawCents > 0) {
                        candidates.add(new Candidate(node.distributorId(), CommissionType.TIER_DIFF, depth, RateBps.ZERO, rawCents));
                    }
                }
            }
        }
    }

    private static CommissionLine toLine(OrderItemCommissionInput input,
                                         CalculationMode mode,
                                         Candidate candidate,
                                         long actualCents) {
        return new CommissionLine(
                input.orderId(),
                input.orderItemId(),
                candidate.beneficiaryDistributorId(),
                candidate.commissionType(),
                candidate.depthLevel(),
                mode,
                input.commissionableAmount(),
                candidate.rateBps(),
                Money.ofCents(actualCents));
    }

    private record Candidate(long beneficiaryDistributorId,
                             CommissionType commissionType,
                             int depthLevel,
                             RateBps rateBps,
                             long rawCents) {
    }
}
