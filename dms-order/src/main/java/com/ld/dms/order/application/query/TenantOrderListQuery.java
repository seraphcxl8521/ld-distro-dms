package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 租户端正向订单分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record TenantOrderListQuery(String orderNo,
                                   String externalOrderNo,
                                   Long distributorId,
                                   OrderStatus orderStatus,
                                   Boolean settlementHold,
                                   LocalDateTime from,
                                   LocalDateTime to,
                                   int pageNo,
                                   int pageSize) {
}
