package com.ld.dms.integration.application.payout;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.integration.api.PayoutExecuteCommand;
import com.ld.dms.integration.api.PayoutExecuteResult;
import com.ld.dms.integration.api.PayoutGatewayStatus;
import com.ld.dms.integration.api.PayoutQueryCommand;
import com.ld.dms.integration.api.PayoutQueryResult;
import com.ld.dms.integration.domain.ChannelConfigEntity;
import com.ld.dms.integration.infrastructure.mapper.ChannelConfigMapper;
import com.ld.dms.integration.infrastructure.payout.SimulatedPayoutChannelAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PayoutGatewayServiceTest {

    private static final long TENANT_ID = 41L;
    private static final String CHANNEL_CODE = "WECHAT_PAYOUT_01";

    private ChannelConfigMapper channelConfigMapper;
    private SimulatedPayoutChannelAdapter simulatedAdapter;
    private PayoutGatewayService service;

    @BeforeEach
    void setUp() {
        channelConfigMapper = mock(ChannelConfigMapper.class);
        simulatedAdapter = new SimulatedPayoutChannelAdapter();
        service = new PayoutGatewayService(channelConfigMapper, List.of(simulatedAdapter));
    }

    @Test
    void executeReturnsSuccessForNormalPayoutNo() {
        stubChannel(activeChannel("PAYOUT_WECHAT"));

        PayoutExecuteResult result = service.executePayout(executeCommand("PAYOUT_1001"));

        assertThat(result.status()).isEqualTo(PayoutGatewayStatus.SUCCESS);
        assertThat(result.channelTradeNo()).isEqualTo("SIM_TX_PAYOUT_1001");
        assertThat(result.failureCode()).isNull();
        assertThat(result.failureReason()).isNull();
    }

    @Test
    void executeReturnsPendingForPendingPrefix() {
        stubChannel(activeChannel("PAYOUT_ALIPAY"));

        PayoutExecuteResult result = service.executePayout(executeCommand("SIM_PENDING_2002"));

        assertThat(result.status()).isEqualTo(PayoutGatewayStatus.PENDING);
        assertThat(result.channelTradeNo()).isEqualTo("SIM_TX_SIM_PENDING_2002");
        assertThat(result.failureCode()).isNull();
    }

    @Test
    void executeReturnsFailedForFailPrefix() {
        stubChannel(activeChannel("PAYOUT_BANK"));

        PayoutExecuteResult result = service.executePayout(executeCommand("SIM_FAIL_3003"));

        assertThat(result.status()).isEqualTo(PayoutGatewayStatus.FAILED);
        assertThat(result.channelTradeNo()).isNull();
        assertThat(result.failureCode()).isEqualTo("SIMULATED_REJECT");
        assertThat(result.failureReason()).isEqualTo("模拟通道明确拒绝");
    }

    @Test
    void queryReturnsSuccessForNormalPayoutNo() {
        stubChannel(activeChannel("PAYOUT_WECHAT"));

        PayoutQueryResult result = service.queryPayout(queryCommand("PAYOUT_1001", "SIM_TX_PAYOUT_1001"));

        assertThat(result.status()).isEqualTo(PayoutGatewayStatus.SUCCESS);
        assertThat(result.channelTradeNo()).isEqualTo("SIM_TX_PAYOUT_1001");
        assertThat(result.failureCode()).isNull();
    }

    @Test
    void queryReturnsPendingForPendingPrefixWithoutSettleTradeNo() {
        stubChannel(activeChannel("PAYOUT_WECHAT"));

        PayoutQueryResult result = service.queryPayout(queryCommand("SIM_PENDING_2002", "SIM_TX_SIM_PENDING_2002"));

        assertThat(result.status()).isEqualTo(PayoutGatewayStatus.PENDING);
        assertThat(result.channelTradeNo()).isEqualTo("SIM_TX_SIM_PENDING_2002");
        assertThat(result.failureCode()).isNull();
    }

    @Test
    void queryReturnsSuccessForPendingPrefixWhenTradeNoContainsSettle() {
        stubChannel(activeChannel("PAYOUT_WECHAT"));

        PayoutQueryResult result = service.queryPayout(
                queryCommand("SIM_PENDING_2002", "SIM_TX_SIM_PENDING_2002_SETTLE"));

        assertThat(result.status()).isEqualTo(PayoutGatewayStatus.SUCCESS);
        assertThat(result.channelTradeNo()).isEqualTo("SIM_TX_SIM_PENDING_2002");
        assertThat(result.failureCode()).isNull();
    }

    @Test
    void queryReturnsFailedForFailPrefix() {
        stubChannel(activeChannel("PAYOUT_WECHAT"));

        PayoutQueryResult result = service.queryPayout(queryCommand("SIM_FAIL_3003", null));

        assertThat(result.status()).isEqualTo(PayoutGatewayStatus.FAILED);
        assertThat(result.channelTradeNo()).isNull();
        assertThat(result.failureCode()).isEqualTo("SIMULATED_REJECT");
        assertThat(result.failureReason()).isEqualTo("模拟通道明确拒绝");
    }

    @Test
    void executeFailsFastWhenNoAdapterMatches() {
        stubChannel(activeChannel("PAYOUT_WECHAT"));
        PayoutGatewayService noAdapterService = new PayoutGatewayService(channelConfigMapper, List.of());

        assertThatThrownBy(() -> noAdapterService.executePayout(executeCommand("PAYOUT_1001")))
                .isInstanceOf(BusinessException.class)
                .hasMessage("当前打款通道尚未接入可用适配器")
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNPROCESSABLE_ENTITY);
    }

    @Test
    void queryFailsFastWhenNoAdapterMatches() {
        stubChannel(activeChannel("PAYOUT_WECHAT"));
        PayoutGatewayService noAdapterService = new PayoutGatewayService(channelConfigMapper, List.of());

        assertThatThrownBy(() -> noAdapterService.queryPayout(queryCommand("PAYOUT_1001", "SIM_TX_PAYOUT_1001")))
                .isInstanceOf(BusinessException.class)
                .hasMessage("当前打款通道尚未接入可用适配器")
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNPROCESSABLE_ENTITY);
    }

    @Test
    void missingChannelReturnsNotFound() {
        when(channelConfigMapper.selectOne(any())).thenReturn(null);
        when(channelConfigMapper.selectList(any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.executePayout(executeCommand("PAYOUT_1001")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void nonPayoutChannelTypeReturnsUnprocessableEntity() {
        stubChannel(channel("MALL_WEBHOOK", "ACTIVE"));

        assertThatThrownBy(() -> service.executePayout(executeCommand("PAYOUT_1001")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNPROCESSABLE_ENTITY);
    }

    @Test
    void inactiveChannelReturnsUnprocessableEntity() {
        stubChannel(channel("PAYOUT_WECHAT", "INACTIVE"));

        assertThatThrownBy(() -> service.executePayout(executeCommand("PAYOUT_1001")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNPROCESSABLE_ENTITY);
    }

    @Test
    void invalidExecuteCommandIsRejectedBeforeQueryingChannel() {
        assertThatThrownBy(() -> service.executePayout(
                new PayoutExecuteCommand(TENANT_ID, " ", "PAYOUT_1001", 100L, "6222", "张三", null)))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        assertThatThrownBy(() -> service.executePayout(
                new PayoutExecuteCommand(TENANT_ID, CHANNEL_CODE, "PAYOUT_1001", 0L, "6222", "张三", null)))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void gatewayServiceAndMethodsAreNotTransactional() {
        assertThat(PayoutGatewayService.class.getAnnotation(Transactional.class)).isNull();
        for (Method method : PayoutGatewayService.class.getDeclaredMethods()) {
            assertThat(method.getAnnotation(Transactional.class))
                    .as("method %s must not be transactional", method.getName())
                    .isNull();
        }
    }

    @Test
    void simulatedAdapterIsComponentAndNonProdOnly() {
        Profile profile = SimulatedPayoutChannelAdapter.class.getAnnotation(Profile.class);
        assertThat(SimulatedPayoutChannelAdapter.class.getAnnotation(Component.class)).isNotNull();
        assertThat(profile).isNotNull();
        assertThat(profile.value()).containsExactly("!prod");
        assertThat(simulatedAdapter.supports(com.ld.dms.integration.domain.ChannelType.PAYOUT_WECHAT)).isTrue();
        assertThat(simulatedAdapter.supports(com.ld.dms.integration.domain.ChannelType.MALL_WEBHOOK)).isFalse();
    }

    private void stubChannel(ChannelConfigEntity entity) {
        when(channelConfigMapper.selectOne(any())).thenReturn(entity);
    }

    private ChannelConfigEntity activeChannel(String channelType) {
        return channel(channelType, "ACTIVE");
    }

    private ChannelConfigEntity channel(String channelType, String status) {
        ChannelConfigEntity entity = new ChannelConfigEntity();
        entity.setTenantId(TENANT_ID);
        entity.setChannelCode(CHANNEL_CODE);
        entity.setChannelType(channelType);
        entity.setStatus(status);
        entity.setDeleteToken(0L);
        return entity;
    }

    private PayoutExecuteCommand executeCommand(String payoutNo) {
        return new PayoutExecuteCommand(TENANT_ID, CHANNEL_CODE, payoutNo, 1200L, "6222020202020202", "张三", "测试打款");
    }

    private PayoutQueryCommand queryCommand(String payoutNo, String channelTradeNo) {
        return new PayoutQueryCommand(TENANT_ID, CHANNEL_CODE, payoutNo, channelTradeNo);
    }
}
