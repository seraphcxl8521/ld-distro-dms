package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.math.BigInteger;
import java.util.Objects;

/**
 * 万分比值对象：整数范围 0..10000，禁止浮点。
 */
public final class RateBps implements Comparable<RateBps> {

    public static final RateBps ZERO = new RateBps(0);
    private static final BigInteger BPS_DENOMINATOR = BigInteger.valueOf(10000L);

    private final int value;

    public RateBps(int value) {
        if (value < 0 || value > 10000) {
            throw new IllegalArgumentException("rateBps must be within 0..10000, got " + value);
        }
        this.value = value;
    }

    public static RateBps of(int value) {
        return new RateBps(value);
    }

    public int value() {
        return value;
    }

    public boolean isZero() {
        return value == 0;
    }

    public RateBps plus(RateBps other) {
        Objects.requireNonNull(other, "other");
        return new RateBps(value + other.value);
    }

    public RateBps minus(RateBps other) {
        Objects.requireNonNull(other, "other");
        return new RateBps(value - other.value);
    }

    /**
     * 计算 floor(base * value / 10000)，使用 BigInteger 防止 long 溢出。
     */
    public Money applyFloor(Money base) {
        Objects.requireNonNull(base, "base");
        if (base.isNegative()) {
            throw new IllegalArgumentException("base must not be negative");
        }
        if (value == 0 || base.isZero()) {
            return Money.ZERO;
        }
        BigInteger result = BigInteger.valueOf(base.cents())
                .multiply(BigInteger.valueOf(value))
                .divide(BPS_DENOMINATOR);
        return Money.ofCents(result.longValueExact());
    }

    @Override
    public int compareTo(RateBps other) {
        Objects.requireNonNull(other, "other");
        return Integer.compare(value, other.value);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RateBps rateBps)) {
            return false;
        }
        return value == rateBps.value;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(value);
    }

    @Override
    public String toString() {
        return "RateBps{value=" + value + '}';
    }
}
