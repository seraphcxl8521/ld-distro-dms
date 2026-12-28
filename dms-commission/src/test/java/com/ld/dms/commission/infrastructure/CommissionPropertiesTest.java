package com.ld.dms.commission.infrastructure;

import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommissionPropertiesTest {

    @Test
    void defaultsMatchDesign() {
        CommissionProperties properties = new CommissionProperties();
        assertThat(properties.getMaxTotalRateBps()).isEqualTo(5000);
        assertThat(properties.getActiveRuleCacheTtlSeconds()).isEqualTo(600);
        assertThat(properties.getEmptyRuleCacheTtlSeconds()).isEqualTo(60);
    }

    @Test
    void maxTotalRateBpsMustStayWithinHardCap() {
        CommissionProperties properties = new CommissionProperties();
        properties.setMaxTotalRateBps(9999);
        assertThat(properties.getMaxTotalRateBps()).isEqualTo(9999);

        assertThatThrownBy(() -> properties.setMaxTotalRateBps(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> properties.setMaxTotalRateBps(10000)).isInstanceOf(IllegalArgumentException.class);
    }
}
