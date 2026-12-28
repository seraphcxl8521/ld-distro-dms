package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.SettlementBucket;

import java.time.LocalDateTime;

/**
 * 资金流水只读视图。
 */
public record LedgerEntryView(long id,
                              long accountId,
                              long distributorId,
                              LedgerBizType bizType,
                              String bizNo,
                              SettlementBucket bucket,
                              long deltaAmount,
                              long balanceBefore,
                              long balanceAfter,
                              LocalDateTime createdAt) {
}
