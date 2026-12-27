package com.ld.dms.commission.domain;

import java.util.Objects;

/**
 * 租户分润策略：自购返佣开关、最大分润深度与单行总佣金率封顶。
 */
public record TenantCommissionPolicy(boolean selfPurchaseEnabled, int maxCommissionDepth, RateBps maxTotalRateBps) {

    public static final RateBps DEFAULT_MAX_TOTAL_RATE_BPS = RateBps.of(5000);

    public TenantCommissionPolicy {
        if (maxCommissionDepth < 1) {
            throw new CommissionDomainException("maxCommissionDepth must be >= 1, got " + maxCommissionDepth);
        }
        Objects.requireNonNull(maxTotalRateBps, "maxTotalRateBps");
        if (maxTotalRateBps.value() >= 10000) {
            throw new CommissionDomainException("maxTotalRateBps must be < 10000, got " + maxTotalRateBps.value());
        }
    }
}
