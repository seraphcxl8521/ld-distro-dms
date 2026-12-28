package com.ld.dms.app.config;

import com.ld.dms.settlement.api.PayoutChannelOutcome;
import com.ld.dms.settlement.api.PayoutChannelPort;
import com.ld.dms.settlement.api.PayoutQueryResult;
import com.ld.dms.settlement.api.PayoutSubmitCommand;
import com.ld.dms.settlement.api.PayoutSubmitResult;
import com.ld.dms.settlement.domain.PayoutChannel;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PayoutChannelConfigTest {

    private static MockEnvironment env(String profile) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profile);
        return env;
    }

    private static final PayoutSubmitCommand COMMAND =
            new PayoutSubmitCommand(1L, "PO-20261228-0001", PayoutChannel.WECHAT, 10000L, "{}");

    private PayoutChannelPort port(MockEnvironment env, boolean mockEnabled, String behavior) {
        SettlementPayoutChannelProperties properties = new SettlementPayoutChannelProperties();
        properties.setMockEnabled(mockEnabled);
        properties.setMockBehavior(behavior);
        return new SettlementPayoutChannelConfig(env, properties).defaultPayoutChannelPort(properties);
    }

    @Test
    void defaultFailClosedWhenMockDisabled() {
        PayoutChannelPort port = port(new MockEnvironment(), false, "SUCCESS");

        PayoutSubmitResult submit = port.submitPayout(COMMAND);
        assertThat(submit.outcome()).isEqualTo(PayoutChannelOutcome.FAILED);
        assertThat(submit.failCode()).isEqualTo("CHANNEL_NOT_CONFIGURED");
        assertThat(submit.failMessage()).isEqualTo("打款通道未配置");

        PayoutQueryResult query = port.queryPayout(1L, COMMAND.payoutNo(), PayoutChannel.WECHAT);
        assertThat(query.outcome()).isEqualTo(PayoutChannelOutcome.UNKNOWN);
        assertThat(query.failCode()).isEqualTo("CHANNEL_NOT_CONFIGURED");
        assertThat(query.failMessage()).isEqualTo("打款通道未配置");
    }

    @Test
    void nonProdMockSuccess() {
        PayoutChannelPort port = port(env("dev"), true, "SUCCESS");

        PayoutSubmitResult submit = port.submitPayout(COMMAND);
        assertThat(submit.outcome()).isEqualTo(PayoutChannelOutcome.SUCCESS);
        assertThat(submit.channelTradeNo()).isEqualTo("MOCK-PO-20261228-0001");

        PayoutQueryResult query = port.queryPayout(1L, COMMAND.payoutNo(), PayoutChannel.WECHAT);
        assertThat(query.outcome()).isEqualTo(PayoutChannelOutcome.SUCCESS);
        assertThat(query.channelTradeNo()).isEqualTo("MOCK-PO-20261228-0001");
    }

    @Test
    void nonProdMockFailed() {
        PayoutChannelPort port = port(env("dev"), true, "FAILED");

        PayoutSubmitResult submit = port.submitPayout(COMMAND);
        assertThat(submit.outcome()).isEqualTo(PayoutChannelOutcome.FAILED);
        assertThat(submit.failCode()).isEqualTo("MOCK_FAILED");

        PayoutQueryResult query = port.queryPayout(1L, COMMAND.payoutNo(), PayoutChannel.WECHAT);
        assertThat(query.outcome()).isEqualTo(PayoutChannelOutcome.FAILED);
        assertThat(query.failCode()).isEqualTo("MOCK_FAILED");
    }

    @Test
    void nonProdMockUnknown() {
        PayoutChannelPort port = port(env("dev"), true, "UNKNOWN");

        assertThat(port.submitPayout(COMMAND).outcome()).isEqualTo(PayoutChannelOutcome.UNKNOWN);
        assertThat(port.queryPayout(1L, COMMAND.payoutNo(), PayoutChannel.WECHAT).outcome())
                .isEqualTo(PayoutChannelOutcome.UNKNOWN);
    }

    @Test
    void prodProfileFailsFastWhenMockEnabled() {
        MockEnvironment env = env("prod");
        SettlementPayoutChannelProperties properties = new SettlementPayoutChannelProperties();
        properties.setMockEnabled(true);

        assertThatThrownBy(() -> new SettlementPayoutChannelConfig(env, properties))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void productionProfileFailsFastWhenMockEnabled() {
        MockEnvironment env = env("production");
        SettlementPayoutChannelProperties properties = new SettlementPayoutChannelProperties();
        properties.setMockEnabled(true);

        assertThatThrownBy(() -> new SettlementPayoutChannelConfig(env, properties))
                .isInstanceOf(IllegalStateException.class);
    }
}
