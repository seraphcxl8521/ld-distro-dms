package com.ld.dms.settlement.api;

import com.ld.dms.settlement.domain.PayoutChannel;

/**
 * 外部打款通道出站端口（由 dms-integration 提供实现，严禁在数据库事务内同步调用）。
 */
public interface PayoutChannelPort {

    PayoutSubmitResult submitPayout(PayoutSubmitCommand command);

    PayoutQueryResult queryPayout(long tenantId, String payoutNo, PayoutChannel channel);
}
