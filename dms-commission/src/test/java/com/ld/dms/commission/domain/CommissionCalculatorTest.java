package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommissionCalculatorTest {

    private final CommissionCalculator calculator = new CommissionCalculator();

    private static AttributionChainNode node(long id, int tierLevel) {
        return new AttributionChainNode(id, tierLevel);
    }

    private static CommissionRuleSpec rule(CommissionStrategyType strategy, CalculationMode mode,
                                           Map<Integer, RateBps> levelRates, Map<Integer, RateBps> tierDiffRates,
                                           Map<Integer, Money> levelFixed, Map<Integer, Money> tierDiffFixed) {
        return new CommissionRuleSpec(1L, strategy, mode, levelRates, tierDiffRates, levelFixed, tierDiffFixed);
    }

    private static CommissionRuleSpec rateRule(CommissionStrategyType strategy,
                                               Map<Integer, RateBps> levelRates, Map<Integer, RateBps> tierDiffRates) {
        return rule(strategy, CalculationMode.RATE_BPS, levelRates, tierDiffRates, Map.of(), Map.of());
    }

    private static CommissionRuleSpec fixedRule(CommissionStrategyType strategy,
                                                Map<Integer, Money> levelFixed, Map<Integer, Money> tierDiffFixed) {
        return rule(strategy, CalculationMode.FIXED_AMOUNT, Map.of(), Map.of(), levelFixed, tierDiffFixed);
    }

    private static OrderItemCommissionInput input(int quantity, Money base, boolean selfPurchase,
                                                  List<AttributionChainNode> chain, TenantCommissionPolicy policy) {
        return new OrderItemCommissionInput(10L, 20L, "SKU-1", "CAT-1", quantity, base, selfPurchase, chain, policy);
    }

    private static TenantCommissionPolicy policy(boolean selfPurchaseEnabled, int maxDepth) {
        return new TenantCommissionPolicy(selfPurchaseEnabled, maxDepth, RateBps.of(5000));
    }

    // ---- 样例 A: HYBRID + 平级/越级 + 深度截断 ----

    @Test
    void sampleA_hybridWithSameTierHigherTierAndDepthTruncation() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.HYBRID,
                Map.of(1, RateBps.of(500), 2, RateBps.of(200)),
                Map.of(1, RateBps.of(300), 3, RateBps.of(800), 4, RateBps.of(1000)));
        List<AttributionChainNode> chain = List.of(
                node(100L, 1), node(200L, 1), node(300L, 3), node(400L, 4));
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false, chain, policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        assertThat(result.lines()).hasSize(4);
        assertLine(result.lines().get(0), 100L, CommissionType.DIRECT, 1, RateBps.of(500), 500L);
        assertLine(result.lines().get(1), 200L, CommissionType.INDIRECT, 2, RateBps.of(200), 200L);
        assertLine(result.lines().get(2), 100L, CommissionType.TIER_DIFF, 1, RateBps.of(300), 300L);
        assertLine(result.lines().get(3), 300L, CommissionType.TIER_DIFF, 3, RateBps.of(500), 500L);
        assertThat(result.totalCommission()).isEqualTo(Money.ofCents(1500));
        assertThat(result.lines()).allSatisfy(l -> {
            assertThat(l.orderId()).isEqualTo(10L);
            assertThat(l.orderItemId()).isEqualTo(20L);
            assertThat(l.calculationMode()).isEqualTo(CalculationMode.RATE_BPS);
            assertThat(l.commissionableAmount()).isEqualTo(Money.ofCents(10000));
        });
        assertThat(result.lines()).noneMatch(l -> l.beneficiaryDistributorId() == 400L);
    }

    private static void assertLine(CommissionLine line, long beneficiary, CommissionType type,
                                   int depth, RateBps rate, long cents) {
        assertThat(line.beneficiaryDistributorId()).isEqualTo(beneficiary);
        assertThat(line.commissionType()).isEqualTo(type);
        assertThat(line.depthLevel()).isEqualTo(depth);
        assertThat(line.rateBps()).isEqualTo(rate);
        assertThat(line.commissionAmount()).isEqualTo(Money.ofCents(cents));
    }

    // ---- 样例 C: FIXED_AMOUNT 超实付额按优先级截断 ----

    @Test
    void sampleC_fixedAmountCappedByCommissionableAmountInPriorityOrder() {
        CommissionRuleSpec fixed = fixedRule(CommissionStrategyType.HYBRID,
                Map.of(1, Money.ofCents(600), 2, Money.ofCents(300)),
                Map.of(2, Money.ofCents(100)));
        ItemOverrideSpec skuOverride = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", true, fixed);
        List<AttributionChainNode> chain = List.of(node(100L, 1), node(200L, 2));
        OrderItemCommissionInput in = input(1, Money.ofCents(700), false, chain, policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, rateRule(CommissionStrategyType.HYBRID, Map.of(), Map.of()), List.of(skuOverride));

        assertThat(result.lines()).hasSize(2);
        assertLine(result.lines().get(0), 100L, CommissionType.DIRECT, 1, RateBps.ZERO, 600L);
        assertLine(result.lines().get(1), 200L, CommissionType.INDIRECT, 2, RateBps.ZERO, 100L);
        assertThat(result.lines()).allMatch(l -> l.calculationMode() == CalculationMode.FIXED_AMOUNT);
        assertThat(result.totalCommission()).isEqualTo(Money.ofCents(700));
    }

    @Test
    void fixedAmountTierDiffCappedAfterMultiLevel() {
        CommissionRuleSpec fixed = fixedRule(CommissionStrategyType.HYBRID,
                Map.of(1, Money.ofCents(300), 2, Money.ofCents(200)),
                Map.of(1, Money.ofCents(100), 2, Money.ofCents(150)));
        // DIRECT 300 + INDIRECT 200 -> cap 550 used, TIER_DIFF(D0 100) -> 50, rest 0
        OrderItemCommissionInput in = input(1, Money.ofCents(550), false,
                List.of(node(100L, 1), node(200L, 2)), policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, fixed, List.of());

        assertThat(result.lines()).hasSize(3);
        assertLine(result.lines().get(0), 100L, CommissionType.DIRECT, 1, RateBps.ZERO, 300L);
        assertLine(result.lines().get(1), 200L, CommissionType.INDIRECT, 2, RateBps.ZERO, 200L);
        assertLine(result.lines().get(2), 100L, CommissionType.TIER_DIFF, 1, RateBps.ZERO, 50L);
        assertThat(result.totalCommission()).isEqualTo(Money.ofCents(550));
    }

    @Test
    void fixedAmountMultipliesByQuantityAndTierDiffUsesUnitDifference() {
        CommissionRuleSpec fixed = fixedRule(CommissionStrategyType.HYBRID,
                Map.of(1, Money.ofCents(100)),
                Map.of(1, Money.ofCents(50), 2, Money.ofCents(80)));
        OrderItemCommissionInput in = input(3, Money.ofCents(10000), false,
                List.of(node(100L, 1), node(200L, 2)), policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, fixed, List.of());

        // DIRECT 100*3=300, INDIRECT none, TIER_DIFF: D0 50*3=150, D1 (80-50)*3=90
        assertThat(result.lines()).hasSize(3);
        assertLine(result.lines().get(0), 100L, CommissionType.DIRECT, 1, RateBps.ZERO, 300L);
        assertLine(result.lines().get(1), 100L, CommissionType.TIER_DIFF, 1, RateBps.ZERO, 150L);
        assertLine(result.lines().get(2), 200L, CommissionType.TIER_DIFF, 2, RateBps.ZERO, 90L);
    }

    @Test
    void fixedAmountRejectsQuantityOverflow() {
        CommissionRuleSpec fixed = fixedRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, Money.ofCents(Long.MAX_VALUE)), Map.of());
        OrderItemCommissionInput in = input(2, Money.ofCents(100), false,
                List.of(node(100L, 1)), policy(true, 3));

        assertThatThrownBy(() -> calculator.calculate(in, fixed, List.of()))
                .isInstanceOf(ArithmeticException.class);
    }

    @Test
    void fixedAmountMultiLevelRejectsNegativeUnit() {
        CommissionRuleSpec fixed = fixedRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, Money.ofCents(-100)), Map.of());
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1)), policy(true, 3));

        assertThatThrownBy(() -> calculator.calculate(in, fixed, List.of()))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("levelFixedPerUnit");
    }

    @Test
    void fixedAmountTierDiffRejectsNegativeUnit() {
        CommissionRuleSpec fixed = fixedRule(CommissionStrategyType.TIER_DIFF,
                Map.of(), Map.of(1, Money.ofCents(-50)));
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1)), policy(true, 3));

        assertThatThrownBy(() -> calculator.calculate(in, fixed, List.of()))
                .isInstanceOf(CommissionDomainException.class)
                .hasMessageContaining("tierDiffFixedPerUnit");
    }

    // ---- 自购开关 ----

    @Test
    void selfPurchaseEnabledStartsFromD0() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(500), 2, RateBps.of(200)), Map.of());
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), true,
                List.of(node(100L, 1), node(200L, 2)), policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        assertThat(result.lines()).hasSize(2);
        assertLine(result.lines().get(0), 100L, CommissionType.DIRECT, 1, RateBps.of(500), 500L);
        assertLine(result.lines().get(1), 200L, CommissionType.INDIRECT, 2, RateBps.of(200), 200L);
    }

    @Test
    void selfPurchaseDisabledSkipsD0AndStartsFromD1() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.HYBRID,
                Map.of(1, RateBps.of(500), 2, RateBps.of(200)),
                Map.of(1, RateBps.of(100), 2, RateBps.of(300)));
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), true,
                List.of(node(100L, 1), node(200L, 2), node(300L, 3), node(400L, 1)), policy(false, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        // D1 becomes depth 1 (DIRECT), D2 depth 2 (INDIRECT), D3 depth 3 (no indirect config)
        assertThat(result.lines()).hasSize(3);
        assertLine(result.lines().get(0), 200L, CommissionType.DIRECT, 1, RateBps.of(500), 500L);
        assertLine(result.lines().get(1), 300L, CommissionType.INDIRECT, 2, RateBps.of(200), 200L);
        // TIER_DIFF starts from D1 (tier 2): 300
        assertLine(result.lines().get(2), 200L, CommissionType.TIER_DIFF, 1, RateBps.of(300), 300L);
        assertThat(result.lines()).noneMatch(l -> l.beneficiaryDistributorId() == 100L);
    }

    @Test
    void selfPurchaseDisabledWithRootOnlyChainReturnsEmpty() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.HYBRID,
                Map.of(1, RateBps.of(500)), Map.of(1, RateBps.of(100)));
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), true,
                List.of(node(100L, 1)), policy(false, 3));

        assertThat(calculator.calculate(in, rule, List.of()).lines()).isEmpty();
    }

    @Test
    void nonSelfPurchaseStartsFromD0EvenWhenSelfPurchaseDisabled() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(500)), Map.of());
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1), node(200L, 2)), policy(false, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        assertThat(result.lines()).hasSize(1);
        assertLine(result.lines().get(0), 100L, CommissionType.DIRECT, 1, RateBps.of(500), 500L);
    }

    @Test
    void depthCapAppliesToBothMultiLevelAndTierDiffAfterSelfSkip() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.HYBRID,
                Map.of(1, RateBps.of(500), 2, RateBps.of(200), 3, RateBps.of(100)),
                Map.of(1, RateBps.of(100), 2, RateBps.of(200), 3, RateBps.of(400)));
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), true,
                List.of(node(100L, 1), node(200L, 2), node(300L, 3), node(400L, 1)), policy(false, 2));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        // effective chain = [D1, D2]
        assertThat(result.lines()).hasSize(4);
        assertLine(result.lines().get(0), 200L, CommissionType.DIRECT, 1, RateBps.of(500), 500L);
        assertLine(result.lines().get(1), 300L, CommissionType.INDIRECT, 2, RateBps.of(200), 200L);
        assertLine(result.lines().get(2), 200L, CommissionType.TIER_DIFF, 1, RateBps.of(200), 200L);
        assertLine(result.lines().get(3), 300L, CommissionType.TIER_DIFF, 2, RateBps.of(200), 200L);
        assertThat(result.lines()).noneMatch(l -> l.beneficiaryDistributorId() == 100L || l.beneficiaryDistributorId() == 400L);
    }

    // ---- 覆盖优先级 ----

    @Test
    void overridePrioritySkuOverCategoryOverDefault() {
        CommissionRuleSpec defaultRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(100)), Map.of());
        CommissionRuleSpec categoryRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(200)), Map.of());
        CommissionRuleSpec skuRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(300)), Map.of());
        ItemOverrideSpec category = new ItemOverrideSpec(OverrideScopeType.CATEGORY, "CAT-1", true, categoryRule);
        ItemOverrideSpec sku = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", true, skuRule);
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1)), policy(true, 3));

        // SKU wins regardless of order
        assertThat(calculator.calculate(in, defaultRule, List.of(category, sku)).lines().get(0).commissionAmount())
                .isEqualTo(Money.ofCents(300));
        assertThat(calculator.calculate(in, defaultRule, List.of(sku, category)).lines().get(0).commissionAmount())
                .isEqualTo(Money.ofCents(300));
        // category when no SKU match
        ItemOverrideSpec otherSku = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-OTHER", true, skuRule);
        assertThat(calculator.calculate(in, defaultRule, List.of(category, otherSku)).lines().get(0).commissionAmount())
                .isEqualTo(Money.ofCents(200));
        // default when nothing matches
        ItemOverrideSpec otherCat = new ItemOverrideSpec(OverrideScopeType.CATEGORY, "CAT-OTHER", true, categoryRule);
        assertThat(calculator.calculate(in, defaultRule, List.of(otherCat, otherSku)).lines().get(0).commissionAmount())
                .isEqualTo(Money.ofCents(100));
        // null override list -> default
        assertThat(calculator.calculate(in, defaultRule, null).lines().get(0).commissionAmount())
                .isEqualTo(Money.ofCents(100));
    }

    @Test
    void nonParticipatingOverrideReturnsEmptyEvenIfLowerPriorityParticipates() {
        CommissionRuleSpec defaultRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(100)), Map.of());
        CommissionRuleSpec categoryRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(200)), Map.of());
        ItemOverrideSpec category = new ItemOverrideSpec(OverrideScopeType.CATEGORY, "CAT-1", true, categoryRule);
        ItemOverrideSpec skuSkip = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", false, null);
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1)), policy(true, 3));

        assertThat(calculator.calculate(in, defaultRule, List.of(category, skuSkip)).lines()).isEmpty();
        assertThat(calculator.calculate(in, defaultRule, List.of(skuSkip)).lines()).isEmpty();
    }

    @Test
    void participatingOverrideWithoutRuleIsRejected() {
        CommissionRuleSpec defaultRule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(100)), Map.of());
        ItemOverrideSpec broken = new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", true, null);
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1)), policy(true, 3));

        assertThatThrownBy(() -> calculator.calculate(in, defaultRule, List.of(broken)))
                .isInstanceOf(CommissionDomainException.class);
    }

    // ---- 极差边界 ----

    @Test
    void tierDiffSkipsUnconfiguredTierLevelSafely() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.TIER_DIFF, Map.of(),
                Map.of(2, RateBps.of(300)));
        // D0 tier 9 unconfigured -> 0, max stays 0; D1 tier 2 -> 300
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 9), node(200L, 2)), policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        assertThat(result.lines()).hasSize(1);
        assertLine(result.lines().get(0), 200L, CommissionType.TIER_DIFF, 2, RateBps.of(300), 300L);
    }

    @Test
    void tierDiffUnconfiguredHigherTierDoesNotResetMaxAllocated() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.TIER_DIFF, Map.of(),
                Map.of(3, RateBps.of(800)));
        // D0 tier 3 -> 800; D1 tier 9 unconfigured -> treated as 0, max stays 800; D2 tier 3 -> 0
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 3), node(200L, 9), node(300L, 3)), policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        assertThat(result.lines()).hasSize(1);
        assertLine(result.lines().get(0), 100L, CommissionType.TIER_DIFF, 1, RateBps.of(800), 800L);
    }

    @Test
    void multiLevelOnlyStrategyDoesNotEmitTierDiff() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(500)), Map.of(1, RateBps.of(300)));
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1)), policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        assertThat(result.lines()).hasSize(1);
        assertThat(result.lines().get(0).commissionType()).isEqualTo(CommissionType.DIRECT);
    }

    // ---- 舍入、0 分过滤、空输入 ----

    @Test
    void floorsRateAndDropsZeroCentLines() {
        // base 33 * 300 / 10000 = 0.99 -> 0 -> filtered; 33 * 500 / 10000 = 1.65 -> 1
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.HYBRID,
                Map.of(1, RateBps.of(500), 2, RateBps.of(300)),
                Map.of(1, RateBps.of(300)));
        OrderItemCommissionInput in = input(1, Money.ofCents(33), false,
                List.of(node(100L, 1), node(200L, 2)), policy(true, 3));

        CommissionCalculationResult result = calculator.calculate(in, rule, List.of());

        assertThat(result.lines()).hasSize(1);
        assertLine(result.lines().get(0), 100L, CommissionType.DIRECT, 1, RateBps.of(500), 1L);
    }

    @Test
    void zeroCommissionableAmountReturnsEmpty() {
        CommissionRuleSpec rule = fixedRule(CommissionStrategyType.HYBRID,
                Map.of(1, Money.ofCents(500)), Map.of(1, Money.ofCents(100)));
        OrderItemCommissionInput in = input(1, Money.ZERO, false,
                List.of(node(100L, 1)), policy(true, 3));

        assertThat(calculator.calculate(in, rule, List.of()).lines()).isEmpty();
    }

    @Test
    void emptyAttributionChainReturnsEmpty() {
        CommissionRuleSpec rule = fixedRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, Money.ofCents(500)), Map.of());
        OrderItemCommissionInput in = input(1, Money.ofCents(1000), false, List.of(), policy(true, 3));

        assertThat(calculator.calculate(in, rule, List.of()).lines()).isEmpty();
    }

    @Test
    void emptyRuleConfigurationProducesNoLines() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.HYBRID, Map.of(), Map.of());
        OrderItemCommissionInput in = input(1, Money.ofCents(10000), false,
                List.of(node(100L, 1), node(200L, 2)), policy(true, 3));

        assertThat(calculator.calculate(in, rule, List.of()).lines()).isEmpty();
    }

    @Test
    void rejectsInvalidInputs() {
        CommissionRuleSpec rule = rateRule(CommissionStrategyType.MULTI_LEVEL_RATE,
                Map.of(1, RateBps.of(500)), Map.of());
        List<AttributionChainNode> chain = List.of(node(100L, 1));

        assertThatThrownBy(() -> calculator.calculate(null, rule, List.of()))
                .isInstanceOf(CommissionDomainException.class);
        assertThatThrownBy(() -> calculator.calculate(input(1, Money.ofCents(100), false, chain, policy(true, 3)), null, List.of()))
                .isInstanceOf(CommissionDomainException.class);
        assertThatThrownBy(() -> calculator.calculate(input(0, Money.ofCents(100), false, chain, policy(true, 3)), rule, List.of()))
                .isInstanceOf(CommissionDomainException.class);
        assertThatThrownBy(() -> calculator.calculate(input(1, Money.ofCents(-1), false, chain, policy(true, 3)), rule, List.of()))
                .isInstanceOf(CommissionDomainException.class);
    }
}
