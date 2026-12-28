package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderStatus;

import java.time.LocalDateTime;

/**
 * 租户端打款执行单分页查询条件：时间范围按 timeField 指定列左闭右开 [from, to)。
 */
public record TenantPayoutListQuery(String payoutNo,
                                    Long withdrawalId,
                                    PayoutChannel payoutChannel,
                                    PayoutOrderStatus status,
                                    String channelTradeNo,
                                    String timeField,
                                    LocalDateTime from,
                                    LocalDateTime to,
                                    String sortBy,
                                    String sortDir,
                                    int pageNo,
                                    int pageSize) {
}
