package com.ld.dms.commission.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 分润模块配置：单行总佣金率封顶与规则缓存 TTL。
 */
@Component
@ConfigurationProperties(prefix = "dms.commission")
public class CommissionProperties {

    private static final int HARD_MAX_TOTAL_RATE_BPS = 9999;

    private int maxTotalRateBps = 5000;
    private int activeRuleCacheTtlSeconds = 600;
    private int emptyRuleCacheTtlSeconds = 60;

    public int getMaxTotalRateBps() { return maxTotalRateBps; }

    public void setMaxTotalRateBps(int maxTotalRateBps) {
        if (maxTotalRateBps < 1 || maxTotalRateBps > HARD_MAX_TOTAL_RATE_BPS) {
            throw new IllegalArgumentException(
                    "dms.commission.max-total-rate-bps must be within 1..9999, got " + maxTotalRateBps);
        }
        this.maxTotalRateBps = maxTotalRateBps;
    }

    public int getActiveRuleCacheTtlSeconds() { return activeRuleCacheTtlSeconds; }

    public void setActiveRuleCacheTtlSeconds(int activeRuleCacheTtlSeconds) {
        if (activeRuleCacheTtlSeconds < 1) {
            throw new IllegalArgumentException(
                    "dms.commission.active-rule-cache-ttl-seconds must be >= 1, got " + activeRuleCacheTtlSeconds);
        }
        this.activeRuleCacheTtlSeconds = activeRuleCacheTtlSeconds;
    }

    public int getEmptyRuleCacheTtlSeconds() { return emptyRuleCacheTtlSeconds; }

    public void setEmptyRuleCacheTtlSeconds(int emptyRuleCacheTtlSeconds) {
        if (emptyRuleCacheTtlSeconds < 1) {
            throw new IllegalArgumentException(
                    "dms.commission.empty-rule-cache-ttl-seconds must be >= 1, got " + emptyRuleCacheTtlSeconds);
        }
        this.emptyRuleCacheTtlSeconds = emptyRuleCacheTtlSeconds;
    }
}
