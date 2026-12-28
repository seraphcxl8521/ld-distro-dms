package com.ld.dms.integration.infrastructure.payout;

import com.ld.dms.integration.api.PayoutExecuteCommand;
import com.ld.dms.integration.api.PayoutExecuteResult;
import com.ld.dms.integration.api.PayoutGatewayStatus;
import com.ld.dms.integration.api.PayoutQueryCommand;
import com.ld.dms.integration.api.PayoutQueryResult;
import com.ld.dms.integration.application.payout.PayoutChannelAdapter;
import com.ld.dms.integration.domain.ChannelConfigEntity;
import com.ld.dms.integration.domain.ChannelType;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 非生产环境模拟打款适配器：按 payoutNo 约定前缀模拟 SUCCESS / PENDING / FAILED 三态。
 */
@Component
@Profile("!prod")
public class SimulatedPayoutChannelAdapter implements PayoutChannelAdapter {

    private static final String PENDING_PREFIX = "SIM_PENDING_";
    private static final String FAIL_PREFIX = "SIM_FAIL_";
    private static final String SIMULATED_REJECT = "SIMULATED_REJECT";
    private static final String SIMULATED_REJECT_REASON = "模拟通道明确拒绝";

    @Override
    public boolean supports(ChannelType channelType) {
        return channelType != null && channelType.isPayout();
    }

    @Override
    public PayoutExecuteResult execute(ChannelConfigEntity channel, PayoutExecuteCommand command) {
        String payoutNo = command.payoutNo();
        if (payoutNo.startsWith(PENDING_PREFIX)) {
            return new PayoutExecuteResult(PayoutGatewayStatus.PENDING, tradeNo(command.payoutNo()),
                    null, null, response("PENDING"));
        }
        if (payoutNo.startsWith(FAIL_PREFIX)) {
            return new PayoutExecuteResult(PayoutGatewayStatus.FAILED, null,
                    SIMULATED_REJECT, SIMULATED_REJECT_REASON, response("FAILED"));
        }
        return new PayoutExecuteResult(PayoutGatewayStatus.SUCCESS, tradeNo(payoutNo),
                null, null, response("SUCCESS"));
    }

    @Override
    public PayoutQueryResult query(ChannelConfigEntity channel, PayoutQueryCommand command) {
        String payoutNo = command.payoutNo();
        if (payoutNo.startsWith(FAIL_PREFIX)) {
            return new PayoutQueryResult(PayoutGatewayStatus.FAILED, null,
                    SIMULATED_REJECT, SIMULATED_REJECT_REASON, response("FAILED"));
        }
        if (payoutNo.startsWith(PENDING_PREFIX)) {
            if (command.channelTradeNo() != null && command.channelTradeNo().contains("SETTLE")) {
                return new PayoutQueryResult(PayoutGatewayStatus.SUCCESS, tradeNo(payoutNo),
                        null, null, response("SUCCESS"));
            }
            return new PayoutQueryResult(PayoutGatewayStatus.PENDING, tradeNo(payoutNo),
                    null, null, response("PENDING"));
        }
        return new PayoutQueryResult(PayoutGatewayStatus.SUCCESS, tradeNo(payoutNo),
                null, null, response("SUCCESS"));
    }

    private String tradeNo(String payoutNo) {
        return "SIM_TX_" + payoutNo;
    }

    private String response(String status) {
        return "{\"simulated\":true,\"status\":\"" + status + "\"}";
    }
}
