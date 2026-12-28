package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 分销商端直推订单分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record DistributorOrderListQuery(OrderStatus orderStatus,
                                        LocalDateTime from,
                                        LocalDateTime to,
                                        int pageNo,
                                        int pageSize) {
}
