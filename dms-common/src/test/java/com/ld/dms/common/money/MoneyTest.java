package com.ld.dms.common.money;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    @Test
    void addsAndSubtractsWithoutFloatingPointLoss() {
        Money a = Money.ofCents(10_001L);
        Money b = Money.ofCents(2_999L);

        assertThat(a.plus(b).cents()).isEqualTo(13_000L);
        assertThat(a.minus(b).cents()).isEqualTo(7_002L);
        assertThat(Money.ZERO.isZero()).isTrue();
        assertThat(Money.ofCents(-1L).isNegative()).isTrue();
    }

    @Test
    void detectsOverflowInsteadOfSilentWraparound() {
        assertThatThrownBy(() -> Money.ofCents(Long.MAX_VALUE).plus(Money.ofCents(1L)))
                .isInstanceOf(ArithmeticException.class);
    }
}
