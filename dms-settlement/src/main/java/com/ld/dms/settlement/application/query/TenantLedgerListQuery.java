package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.SettlementBucket;

import java.time.LocalDateTime;

/**
 * 租户端资金流水分页查询条件：时间范围按 timeField 指定列左闭右开 [from, to)，缺省 createdAt。
 */
public record TenantLedgerListQuery(Long distributorId,
                                    LedgerBizType bizType,
                                    SettlementBucket bucket,
                                    String bizNo,
                                    String timeField,
                                    LocalDateTime from,
                                    LocalDateTime to,
                                    String sortBy,
                                    String sortDir,
                                    int pageNo,
                                    int pageSize) {
}
