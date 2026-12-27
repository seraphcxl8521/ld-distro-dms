package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommissionRuleValidatorTest {

    private final CommissionRuleValidator validator = new CommissionRuleValidator();

    private static TenantCommissionPolicy policy(int maxDepth, int maxTotalRateBps) {
        return new TenantCommissionPolicy(true, maxDepth, RateBps.of(maxTotalRateBps));
    }

    private static Map<Integer, RateBps> rateMap(Object... pairs) {
        Map<Integer, RateBps> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((Integer) pairs[i], (RateBps) pairs[i + 1]);
        }
        return map;
    }

    private static Map<Integer, Money> fixedMap(Object... pairs) {
        Map<Integer, Money> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((Integer) pairs[i], (Money) pairs[i + 1]);
        }
        return map;
    }

    private static CommissionRuleSpec rateRule(CommissionStrategyType strategy,
                                               Map<Integer, RateBps> levelRates,
                                               Map<Integer, RateBps> tierDiffRates) {
        return new CommissionRuleSpec(1L, strategy, CalculationMode.RATE_BPS,
                levelRates, tierDiffRates, Map.of(), Map.of());
    }

    private static CommissionRuleSpec fixedRule(CommissionStrategyType strategy,
                                                Map<Integer, Money> levelFixed,
                                                Map<Integer, Money> tierFixed) {
        return new CommissionRuleSpec(1L, strategy, CalculationMode.FIXED_AMOUNT,
                Map.of(), Map.of(), levelFixed, tierFixed);
    }

    // --- RATE_BPS: MULTI_LEVEL_RATE ---

    @Test
    void multiLevelRateWithinCapPasses() {
        // depths 1,2 within maxDepth=2 -> 500+200=700 <= 5000
        var rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(500), 2, RateBps.of(200)), Map.of());
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void multiLevelRateExceedsTenantCapRejected() {
        var rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(3000), 2, RateBps.of(2500)), Map.of());
        assertThatThrownBy(() -> validator.validate(rule, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("5500")
                .hasMessageContaining("5000");
    }

    @Test
    void multiLevelRateExactlyAtCapPasses() {
        var rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(3000), 2, RateBps.of(2000)), Map.of());
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void multiLevelRateIgnoresDepthsBeyondMaxDepth() {
        // depth 3 = 9000 beyond maxDepth=2, only depths 1+2=700 counted
        var rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(500), 2, RateBps.of(200), 3, RateBps.of(9000)), Map.of());
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void multiLevelRateRequiresPositiveConfig() {
        var empty = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE, Map.of(), Map.of());
        assertThatThrownBy(() -> validator.validate(empty, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
        var allZero = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(0)), Map.of());
        assertThatThrownBy(() -> validator.validate(allZero, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
        // positive only beyond maxDepth is not effective
        var beyondDepth = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(3, RateBps.of(500)), Map.of());
        assertThatThrownBy(() -> validator.validate(beyondDepth, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void rateKeyMustBeAtLeastOne() {
        var levelKeyZero = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(0, RateBps.of(100)), Map.of());
        assertThatThrownBy(() -> validator.validate(levelKeyZero, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
        var tierKeyZero = rateRule(CommissionStrategyType.TIER_DIFF,
                Map.of(), rateMap(0, RateBps.of(100)));
        assertThatThrownBy(() -> validator.validate(tierKeyZero, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    // --- RATE_BPS: TIER_DIFF ---

    @Test
    void tierDiffTakesMaxRate() {
        var rule = rateRule(CommissionStrategyType.TIER_DIFF,
                Map.of(), rateMap(1, RateBps.of(300), 2, RateBps.of(800), 3, RateBps.of(500)));
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void tierDiffExceedsCapRejected() {
        var rule = rateRule(CommissionStrategyType.TIER_DIFF,
                Map.of(), rateMap(1, RateBps.of(300), 3, RateBps.of(6000)));
        assertThatThrownBy(() -> validator.validate(rule, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("6000");
    }

    @Test
    void tierDiffRequiresPositiveConfig() {
        var rule = rateRule(CommissionStrategyType.TIER_DIFF, Map.of(), Map.of());
        assertThatThrownBy(() -> validator.validate(rule, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    // --- RATE_BPS: HYBRID ---

    @Test
    void hybridSumsMultiLevelAndTierMax() {
        // 500+200=700 + 800 = 1500 <= 5000
        var ok = rateRule(CommissionStrategyType.HYBRID,
                rateMap(1, RateBps.of(500), 2, RateBps.of(200)),
                rateMap(1, RateBps.of(300), 3, RateBps.of(800)));
        assertThatCode(() -> validator.validate(ok, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void hybridExceedsCapRejected() {
        var rule = rateRule(CommissionStrategyType.HYBRID,
                rateMap(1, RateBps.of(3000), 2, RateBps.of(1000)),
                rateMap(1, RateBps.of(2000)));
        assertThatThrownBy(() -> validator.validate(rule, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("6000");
    }

    @Test
    void hybridRequiresBothPartsPositive() {
        var missingTier = rateRule(CommissionStrategyType.HYBRID,
                rateMap(1, RateBps.of(500)), Map.of());
        assertThatThrownBy(() -> validator.validate(missingTier, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
        var missingLevel = rateRule(CommissionStrategyType.HYBRID,
                Map.of(), rateMap(1, RateBps.of(300)));
        assertThatThrownBy(() -> validator.validate(missingLevel, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void theoreticalMaxAtHardLimitRejected() {
        // policy cap max is <10000 (constructor), so use tier rate 5000 with cap 9000 and multi sum 5000 => 10000
        var rule = rateRule(CommissionStrategyType.HYBRID,
                rateMap(1, RateBps.of(5000)), rateMap(1, RateBps.of(5000)));
        assertThatThrownBy(() -> validator.validate(rule, policy(2, 9000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("10000");
    }

    // --- FIXED_AMOUNT ---

    @Test
    void fixedMultiLevelPasses() {
        var rule = fixedRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                fixedMap(1, Money.ofCents(500), 2, Money.ofCents(200)), Map.of());
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void fixedZeroIsAllowedWhenAnotherPositive() {
        var rule = fixedRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                fixedMap(1, Money.ZERO, 2, Money.ofCents(200)), Map.of());
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void fixedNegativeRejected() {
        var rule = fixedRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                fixedMap(1, Money.ofCents(-1)), Map.of());
        assertThatThrownBy(() -> validator.validate(rule, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void fixedRequiresPositiveConfigByStrategy() {
        var levelAllZero = fixedRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                fixedMap(1, Money.ZERO), Map.of());
        assertThatThrownBy(() -> validator.validate(levelAllZero, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);

        var tierAllZero = fixedRule(CommissionStrategyType.TIER_DIFF,
                Map.of(), fixedMap(1, Money.ZERO));
        assertThatThrownBy(() -> validator.validate(tierAllZero, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);

        var hybridMissingTier = fixedRule(CommissionStrategyType.HYBRID,
                fixedMap(1, Money.ofCents(100)), Map.of());
        assertThatThrownBy(() -> validator.validate(hybridMissingTier, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void fixedKeyMustBeAtLeastOne() {
        var rule = fixedRule(CommissionStrategyType.TIER_DIFF,
                Map.of(), fixedMap(0, Money.ofCents(100)));
        assertThatThrownBy(() -> validator.validate(rule, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void fixedTierDiffPasses() {
        var rule = fixedRule(CommissionStrategyType.TIER_DIFF,
                Map.of(), fixedMap(1, Money.ofCents(100), 2, Money.ofCents(300)));
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    @Test
    void fixedHybridPasses() {
        var rule = fixedRule(CommissionStrategyType.HYBRID,
                fixedMap(1, Money.ofCents(500)), fixedMap(2, Money.ofCents(100)));
        assertThatCode(() -> validator.validate(rule, policy(2, 5000))).doesNotThrowAnyException();
    }

    // --- Override ---

    @Test
    void overrideNotParticipatingPassesWithValidScopeAndTargetAndNullRule() {
        var override = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", false, null);
        assertThatCode(() -> validator.validateOverride(override, policy(2, 5000)))
                .doesNotThrowAnyException();
    }

    @Test
    void overrideNotParticipatingStillRejectsMissingScopeOrBlankTarget() {
        var nullScope = new ItemOverrideSpec(null, "SKU-1", false, null);
        assertThatThrownBy(() -> validator.validateOverride(nullScope, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("scopeType");

        var nullTarget = new ItemOverrideSpec(OverrideScopeType.SKU, null, false, null);
        assertThatThrownBy(() -> validator.validateOverride(nullTarget, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("externalTargetId");

        var blankTarget = new ItemOverrideSpec(OverrideScopeType.CATEGORY, "  ", false, null);
        assertThatThrownBy(() -> validator.validateOverride(blankTarget, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("externalTargetId");
    }

    @Test
    void overrideParticipatingValidPasses() {
        var overrideRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(500)), Map.of());
        var override = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", true, overrideRule);
        assertThatCode(() -> validator.validateOverride(override, policy(2, 5000)))
                .doesNotThrowAnyException();
    }

    @Test
    void overrideParticipatingRejectsMissingRuleScopeOrBlankTarget() {
        var validRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(500)), Map.of());

        var nullRule = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", true, null);
        assertThatThrownBy(() -> validator.validateOverride(nullRule, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);

        var nullScope = new ItemOverrideSpec(null, "SKU-1", true, validRule);
        assertThatThrownBy(() -> validator.validateOverride(nullScope, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);

        var blankTarget = new ItemOverrideSpec(OverrideScopeType.CATEGORY, "  ", true, validRule);
        assertThatThrownBy(() -> validator.validateOverride(blankTarget, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }

    @Test
    void overrideParticipatingDelegatesRuleCapCheck() {
        var overCapRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(6000)), Map.of());
        var override = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", true, overCapRule);
        assertThatThrownBy(() -> validator.validateOverride(override, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("6000");
    }

    @Test
    void nullRuleOrPolicyRejected() {
        var rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                rateMap(1, RateBps.of(500)), Map.of());
        assertThatThrownBy(() -> validator.validate(null, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
        assertThatThrownBy(() -> validator.validate(rule, null))
                .isInstanceOf(CommissionDomainException.class);
        assertThatThrownBy(() -> validator.validateOverride(null, policy(2, 5000)))
                .isInstanceOf(CommissionDomainException.class);
    }
}
