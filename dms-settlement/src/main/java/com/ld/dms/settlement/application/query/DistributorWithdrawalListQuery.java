package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.WithdrawalStatus;

import java.time.LocalDateTime;

/**
 * 分销商端提现申请分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record DistributorWithdrawalListQuery(WithdrawalStatus status,
                                             LocalDateTime from,
                                             LocalDateTime to,
                                             int pageNo,
                                             int pageSize) {
}
