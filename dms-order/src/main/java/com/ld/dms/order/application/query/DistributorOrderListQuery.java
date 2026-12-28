package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 分销商端直推订单分页查询条件：timeField/from/to 按业务时间左闭右开 [from, to)，sortBy/sortDir 走白名单。
 */
public record DistributorOrderListQuery(OrderStatus orderStatus,
                                        LocalDateTime from,
                                        LocalDateTime to,
                                        String timeField,
                                        String sortBy,
                                        String sortDir,
                                        int pageNo,
                                        int pageSize) {

    public DistributorOrderListQuery(OrderStatus orderStatus,
                                     LocalDateTime from,
                                     LocalDateTime to,
                                     int pageNo,
                                     int pageSize) {
        this(orderStatus, from, to, null, null, null, pageNo, pageSize);
    }
}
