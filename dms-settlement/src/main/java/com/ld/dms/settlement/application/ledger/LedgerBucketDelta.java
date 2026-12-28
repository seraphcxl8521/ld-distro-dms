package com.ld.dms.settlement.application.ledger;

import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.SettlementBucket;

/**
 * 单个资金桶的原子变动指令：同一次业务事件每个受影响桶生成一条流水。
 */
public record LedgerBucketDelta(SettlementBucket bucket, LedgerBizType bizType, long deltaAmount) {
}
