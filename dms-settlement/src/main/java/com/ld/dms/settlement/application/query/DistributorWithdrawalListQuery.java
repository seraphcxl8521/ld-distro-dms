package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.WithdrawalStatus;

import java.time.LocalDateTime;

/**
 * 分销商端提现申请分页查询条件：时间范围按 timeField 指定列左闭右开 [from, to)，缺省 createdAt。
 */
public record DistributorWithdrawalListQuery(WithdrawalStatus status,
                                             String timeField,
                                             LocalDateTime from,
                                             LocalDateTime to,
                                             String sortBy,
                                             String sortDir,
                                             int pageNo,
                                             int pageSize) {
}
