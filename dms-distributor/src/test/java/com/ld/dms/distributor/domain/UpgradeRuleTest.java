package com.ld.dms.distributor.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UpgradeRuleTest {

    @Test
    void allRequiresEveryConfiguredThreshold() {
        UpgradeRule rule = new UpgradeRule(UpgradeRule.MatchMode.ALL, 100_00L, 3, 2);

        assertThat(rule.matches(99_99L, 3, 2)).isFalse();
        assertThat(rule.matches(100_00L, 2, 2)).isFalse();
        assertThat(rule.matches(100_00L, 3, 1)).isFalse();
        assertThat(rule.matches(100_00L, 3, 2)).isTrue();
    }

    @Test
    void anyRequiresAtLeastOneConfiguredThreshold() {
        UpgradeRule rule = new UpgradeRule(UpgradeRule.MatchMode.ANY, 100_00L, 3, 2);

        assertThat(rule.matches(0L, 0, 0)).isFalse();
        assertThat(rule.matches(100_00L, 0, 0)).isTrue();
        assertThat(rule.matches(0L, 3, 0)).isTrue();
        assertThat(rule.matches(0L, 0, 2)).isTrue();
    }

    @Test
    void nonPositiveOrNullThresholdsAreUnlimited() {
        UpgradeRule rule = new UpgradeRule(UpgradeRule.MatchMode.ALL, 0L, -1, null);

        assertThat(rule.matches(0L, 0, 0)).isFalse();

        UpgradeRule onlyOrders = new UpgradeRule(UpgradeRule.MatchMode.ALL, 0L, 3, -5);
        assertThat(onlyOrders.matches(0L, 2, 0)).isFalse();
        assertThat(onlyOrders.matches(0L, 3, 0)).isTrue();
    }

    @Test
    void emptyRuleNeverTriggersAndNullMatchModeDefaultsToAll() {
        assertThat(UpgradeRule.empty().matches(Long.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE)).isFalse();
        assertThat(new UpgradeRule(null, 10L, null, null).matchMode()).isEqualTo(UpgradeRule.MatchMode.ALL);
    }
}
