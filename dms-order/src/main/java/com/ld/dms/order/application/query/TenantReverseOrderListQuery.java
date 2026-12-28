package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;

import java.time.LocalDateTime;

/**
 * 租户端逆向订单分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record TenantReverseOrderListQuery(String reverseNo,
                                          String externalReverseNo,
                                          Long orderId,
                                          ReverseOrderStatus status,
                                          ReverseType reverseType,
                                          LocalDateTime from,
                                          LocalDateTime to,
                                          int pageNo,
                                          int pageSize) {
}
