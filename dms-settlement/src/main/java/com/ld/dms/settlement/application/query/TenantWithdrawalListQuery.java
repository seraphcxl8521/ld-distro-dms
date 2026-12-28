package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.WithdrawalStatus;

import java.time.LocalDateTime;

/**
 * 租户端提现申请分页查询条件：时间范围按 timeField 指定列左闭右开 [from, to)，缺省 createdAt。
 */
public record TenantWithdrawalListQuery(Long distributorId,
                                        WithdrawalStatus status,
                                        PayoutChannel payoutChannel,
                                        String withdrawNo,
                                        String timeField,
                                        LocalDateTime from,
                                        LocalDateTime to,
                                        String sortBy,
                                        String sortDir,
                                        int pageNo,
                                        int pageSize) {
}
