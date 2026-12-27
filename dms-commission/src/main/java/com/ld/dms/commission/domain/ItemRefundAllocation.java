package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

/**
 * 单订单行退款分摊结果：本次分摊额、累计已退额与是否退完。
 */
public record ItemRefundAllocation(long orderItemId,
                                   Money allocatedRefundAmount,
                                   Money cumulativeRefundedAmount,
                                   boolean fullyRefunded) {
}
