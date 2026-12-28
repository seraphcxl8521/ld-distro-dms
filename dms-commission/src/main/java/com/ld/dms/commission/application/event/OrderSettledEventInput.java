package com.ld.dms.commission.application.event;

import java.time.LocalDateTime;

/**
 * 上游 DistributionOrderSettled 事件的模块内输入模型（不依赖 dms-order）：仅保留结算所需字段。
 */
public record OrderSettledEventInput(long tenantId,
                                     long orderId,
                                     String orderNo,
                                     LocalDateTime settledAt) {
}
