package com.ld.dms.integration.application.payout;

import com.ld.dms.integration.api.PayoutExecuteCommand;
import com.ld.dms.integration.api.PayoutExecuteResult;
import com.ld.dms.integration.api.PayoutQueryCommand;
import com.ld.dms.integration.api.PayoutQueryResult;
import com.ld.dms.integration.domain.ChannelConfigEntity;
import com.ld.dms.integration.domain.ChannelType;

/**
 * 打款渠道适配器 SPI：按渠道类型路由至具体实现。
 */
public interface PayoutChannelAdapter {

    boolean supports(ChannelType channelType);

    PayoutExecuteResult execute(ChannelConfigEntity channel, PayoutExecuteCommand command);

    PayoutQueryResult query(ChannelConfigEntity channel, PayoutQueryCommand command);
}
