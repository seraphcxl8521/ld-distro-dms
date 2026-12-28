package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.WithdrawalStatus;

import java.time.LocalDateTime;

/**
 * 租户端提现申请分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record TenantWithdrawalListQuery(Long distributorId,
                                        WithdrawalStatus status,
                                        PayoutChannel payoutChannel,
                                        String withdrawNo,
                                        LocalDateTime from,
                                        LocalDateTime to,
                                        int pageNo,
                                        int pageSize) {
}
