package com.ld.dms.app.config;

import com.ld.dms.settlement.api.PayoutChannelOutcome;
import com.ld.dms.settlement.api.PayoutChannelPort;
import com.ld.dms.settlement.api.PayoutQueryResult;
import com.ld.dms.settlement.api.PayoutSubmitCommand;
import com.ld.dms.settlement.api.PayoutSubmitResult;
import com.ld.dms.settlement.domain.PayoutChannel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.Locale;

/**
 * 默认打款通道装配：无真实实现时 Fail-Closed；生产环境开启模拟通道直接拒绝启动。
 */
@Configuration
@EnableConfigurationProperties(SettlementPayoutChannelProperties.class)
public class SettlementPayoutChannelConfig {

    private static final String CHANNEL_NOT_CONFIGURED = "CHANNEL_NOT_CONFIGURED";
    private static final String CHANNEL_NOT_CONFIGURED_MESSAGE = "打款通道未配置";
    private static final String MOCK_FAILED = "MOCK_FAILED";

    public SettlementPayoutChannelConfig(
            Environment environment,
            SettlementPayoutChannelProperties properties) {
        if (properties.isMockEnabled() && isProduction(environment)) {
            throw new IllegalStateException("生产环境禁止开启打款模拟通道（dms.settlement.payout.mock-enabled=true）");
        }
        if (properties.isMockEnabled()) {
            String behavior = normalizeBehavior(properties.getMockBehavior());
            if (!isSupportedBehavior(behavior)) {
                throw new IllegalArgumentException(
                        "不支持的打款模拟行为：" + properties.getMockBehavior());
            }
        }
    }

    @Bean
    @ConditionalOnMissingBean(PayoutChannelPort.class)
    public PayoutChannelPort defaultPayoutChannelPort(SettlementPayoutChannelProperties properties) {
        if (!properties.isMockEnabled()) {
            return new PayoutChannelPort() {
                @Override
                public PayoutSubmitResult submitPayout(PayoutSubmitCommand command) {
                    return new PayoutSubmitResult(
                            PayoutChannelOutcome.FAILED, null, CHANNEL_NOT_CONFIGURED, CHANNEL_NOT_CONFIGURED_MESSAGE);
                }

                @Override
                public PayoutQueryResult queryPayout(long tenantId, String payoutNo, PayoutChannel channel) {
                    return new PayoutQueryResult(
                            PayoutChannelOutcome.UNKNOWN, null, CHANNEL_NOT_CONFIGURED, CHANNEL_NOT_CONFIGURED_MESSAGE);
                }
            };
        }
        String behavior = normalizeBehavior(properties.getMockBehavior());
        return new PayoutChannelPort() {
            @Override
            public PayoutSubmitResult submitPayout(PayoutSubmitCommand command) {
                return new PayoutSubmitResult(
                        outcome(behavior),
                        tradeNo(behavior, command.payoutNo()),
                        failCode(behavior),
                        failMessage(behavior));
            }

            @Override
            public PayoutQueryResult queryPayout(long tenantId, String payoutNo, PayoutChannel channel) {
                return new PayoutQueryResult(
                        outcome(behavior),
                        tradeNo(behavior, payoutNo),
                        failCode(behavior),
                        failMessage(behavior));
            }
        };
    }

    private static boolean isProduction(Environment environment) {
        return Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> "prod".equalsIgnoreCase(profile)
                        || "production".equalsIgnoreCase(profile));
    }

    private static String normalizeBehavior(String mockBehavior) {
        return mockBehavior == null ? "" : mockBehavior.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean isSupportedBehavior(String behavior) {
        return "SUCCESS".equals(behavior) || "FAILED".equals(behavior) || "UNKNOWN".equals(behavior);
    }

    private static PayoutChannelOutcome outcome(String behavior) {
        return PayoutChannelOutcome.valueOf(behavior);
    }

    private static String tradeNo(String behavior, String payoutNo) {
        return "SUCCESS".equals(behavior) ? "MOCK-" + payoutNo : null;
    }

    private static String failCode(String behavior) {
        return "FAILED".equals(behavior) ? MOCK_FAILED : null;
    }

    private static String failMessage(String behavior) {
        return "FAILED".equals(behavior) ? "模拟打款失败" : null;
    }
}
