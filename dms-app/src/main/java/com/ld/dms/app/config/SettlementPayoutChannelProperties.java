package com.ld.dms.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 打款通道默认装配配置：默认 Fail-Closed，仅非生产环境允许显式开启模拟通道。
 */
@ConfigurationProperties(prefix = "dms.settlement.payout")
public class SettlementPayoutChannelProperties {

    private boolean mockEnabled = false;
    private String mockBehavior = "SUCCESS";

    public boolean isMockEnabled() {
        return mockEnabled;
    }

    public void setMockEnabled(boolean mockEnabled) {
        this.mockEnabled = mockEnabled;
    }

    public String getMockBehavior() {
        return mockBehavior;
    }

    public void setMockBehavior(String mockBehavior) {
        this.mockBehavior = mockBehavior;
    }
}
