package com.ld.dms.commission.infrastructure.cache;

import com.ld.dms.commission.application.event.ActiveRuleSnapshot;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.ItemOverrideSpec;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.common.money.Money;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生效规则快照的专用缓存 DTO：避免给纯领域 record/值对象添加 Jackson 注解。
 */
record ActiveRuleSnapshotCache(long ruleId,
                               RuleSpecCache defaultRule,
                               List<ItemOverrideCache> overrides) {

    static ActiveRuleSnapshotCache from(ActiveRuleSnapshot snapshot) {
        return new ActiveRuleSnapshotCache(
                snapshot.ruleId(),
                RuleSpecCache.from(snapshot.defaultRule()),
                snapshot.overrides().stream().map(ItemOverrideCache::from).toList());
    }

    ActiveRuleSnapshot toSnapshot() {
        List<ItemOverrideSpec> specs = overrides == null
                ? List.of()
                : overrides.stream().map(ItemOverrideCache::toSpec).toList();
        return new ActiveRuleSnapshot(ruleId, defaultRule.toSpec(), specs);
    }

    record RuleSpecCache(long ruleId,
                         CommissionStrategyType strategyType,
                         CalculationMode mode,
                         Map<Integer, Integer> levelRates,
                         Map<Integer, Integer> tierDiffRates,
                         Map<Integer, Long> levelFixedPerUnit,
                         Map<Integer, Long> tierDiffFixedPerUnit) {

        static RuleSpecCache from(CommissionRuleSpec spec) {
            return new RuleSpecCache(
                    spec.ruleId(),
                    spec.strategyType(),
                    spec.mode(),
                    toRateMap(spec.levelRates()),
                    toRateMap(spec.tierDiffRates()),
                    toFixedMap(spec.levelFixedPerUnit()),
                    toFixedMap(spec.tierDiffFixedPerUnit()));
        }

        CommissionRuleSpec toSpec() {
            return new CommissionRuleSpec(
                    ruleId,
                    strategyType,
                    mode,
                    toRateSpecMap(levelRates),
                    toRateSpecMap(tierDiffRates),
                    toFixedSpecMap(levelFixedPerUnit),
                    toFixedSpecMap(tierDiffFixedPerUnit));
        }

        private static Map<Integer, Integer> toRateMap(Map<Integer, RateBps> source) {
            Map<Integer, Integer> result = new LinkedHashMap<>();
            if (source != null) {
                source.forEach((key, value) -> result.put(key, value.value()));
            }
            return result;
        }

        private static Map<Integer, Long> toFixedMap(Map<Integer, Money> source) {
            Map<Integer, Long> result = new LinkedHashMap<>();
            if (source != null) {
                source.forEach((key, value) -> result.put(key, value.cents()));
            }
            return result;
        }

        private static Map<Integer, RateBps> toRateSpecMap(Map<Integer, Integer> source) {
            Map<Integer, RateBps> result = new LinkedHashMap<>();
            if (source != null) {
                source.forEach((key, value) -> result.put(key, RateBps.of(value)));
            }
            return result;
        }

        private static Map<Integer, Money> toFixedSpecMap(Map<Integer, Long> source) {
            Map<Integer, Money> result = new LinkedHashMap<>();
            if (source != null) {
                source.forEach((key, value) -> result.put(key, Money.ofCents(value)));
            }
            return result;
        }
    }

    record ItemOverrideCache(OverrideScopeType scopeType,
                             String externalTargetId,
                             boolean participate,
                             RuleSpecCache overrideRule) {

        static ItemOverrideCache from(ItemOverrideSpec spec) {
            return new ItemOverrideCache(
                    spec.scopeType(),
                    spec.externalTargetId(),
                    spec.participate(),
                    spec.overrideRule() == null ? null : RuleSpecCache.from(spec.overrideRule()));
        }

        ItemOverrideSpec toSpec() {
            return new ItemOverrideSpec(
                    scopeType,
                    externalTargetId,
                    participate,
                    overrideRule == null ? null : overrideRule.toSpec());
        }
    }
}
