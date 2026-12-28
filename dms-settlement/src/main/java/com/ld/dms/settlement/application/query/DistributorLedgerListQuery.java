package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.SettlementBucket;

import java.time.LocalDateTime;

/**
 * 分销商端资金流水分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record DistributorLedgerListQuery(LedgerBizType bizType,
                                         SettlementBucket bucket,
                                         LocalDateTime from,
                                         LocalDateTime to,
                                         int pageNo,
                                         int pageSize) {
}
