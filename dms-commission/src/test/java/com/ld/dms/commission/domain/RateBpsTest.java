package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateBpsTest {

    @Test
    void zeroConstantAndOfAreValid() {
        assertThat(RateBps.ZERO.value()).isZero();
        assertThat(RateBps.ZERO.isZero()).isTrue();
        assertThat(RateBps.of(0).isZero()).isTrue();
        assertThat(RateBps.of(1).isZero()).isFalse();
        assertThat(RateBps.of(10000).value()).isEqualTo(10000);
        assertThat(RateBps.of(5000).value()).isEqualTo(5000);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, -10000, 10001, Integer.MAX_VALUE, Integer.MIN_VALUE})
    void rejectsOutOfRangeValue(int value) {
        assertThatThrownBy(() -> RateBps.of(value))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RateBps(value))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void plusAndMinusStayWithinRange() {
        assertThat(RateBps.of(300).plus(RateBps.of(200))).isEqualTo(RateBps.of(500));
        assertThat(RateBps.of(300).minus(RateBps.of(200))).isEqualTo(RateBps.of(100));
        assertThat(RateBps.of(10000).minus(RateBps.of(10000))).isEqualTo(RateBps.ZERO);

        assertThatThrownBy(() -> RateBps.of(10000).plus(RateBps.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RateBps.ZERO.minus(RateBps.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void compareToAndEquality() {
        assertThat(RateBps.of(100).compareTo(RateBps.of(200))).isNegative();
        assertThat(RateBps.of(200).compareTo(RateBps.of(200))).isZero();
        assertThat(RateBps.of(300).compareTo(RateBps.of(200))).isPositive();
        assertThat(RateBps.of(300)).isEqualTo(RateBps.of(300));
        assertThat(RateBps.of(300).hashCode()).isEqualTo(RateBps.of(300).hashCode());
        assertThat(RateBps.of(300)).isNotEqualTo(RateBps.of(301));
        assertThatThrownBy(() -> RateBps.of(100).compareTo(null))
                .isInstanceOf(NullPointerException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "0, 10000, 0",
            "1, 10000, 1",
            "5000, 10000, 5000",
            "500, 10000, 500",
            "300, 10000, 300",
            "333, 10, 0",
            "333, 100, 3",
            "333, 999, 33",
            "5000, 1, 0",
            "5000, 3, 1",
            "10000, 12345, 12345"
    })
    void applyFloorRoundsDown(int bps, long baseCents, long expectedCents) {
        assertThat(RateBps.of(bps).applyFloor(Money.ofCents(baseCents)))
                .isEqualTo(Money.ofCents(expectedCents));
    }

    @Test
    void applyFloorHandlesLargeAmountsWithoutLongOverflow() {
        long large = Long.MAX_VALUE;
        assertThat(RateBps.of(10000).applyFloor(Money.ofCents(large)))
                .isEqualTo(Money.ofCents(large));
        assertThat(RateBps.of(5000).applyFloor(Money.ofCents(large)))
                .isEqualTo(Money.ofCents(large / 2));
        assertThat(RateBps.of(1).applyFloor(Money.ofCents(large)))
                .isEqualTo(Money.ofCents(Math.floorDiv(large, 10000L)));
        assertThat(RateBps.of(5000).applyFloor(Money.ZERO)).isEqualTo(Money.ZERO);
    }

    @Test
    void applyFloorRejectsNegativeBaseAndNull() {
        assertThatThrownBy(() -> RateBps.of(100).applyFloor(Money.ofCents(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RateBps.of(100).applyFloor(null))
                .isInstanceOf(NullPointerException.class);
    }
}
