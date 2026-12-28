package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 租户端正向订单分页查询条件：timeField/from/to 按业务时间左闭右开 [from, to)，sortBy/sortDir 走白名单。
 */
public record TenantOrderListQuery(String orderNo,
                                   String externalOrderNo,
                                   Long distributorId,
                                   OrderStatus orderStatus,
                                   Boolean settlementHold,
                                   LocalDateTime from,
                                   LocalDateTime to,
                                   String timeField,
                                   String sortBy,
                                   String sortDir,
                                   int pageNo,
                                   int pageSize) {

    public TenantOrderListQuery(String orderNo,
                                String externalOrderNo,
                                Long distributorId,
                                OrderStatus orderStatus,
                                Boolean settlementHold,
                                LocalDateTime from,
                                LocalDateTime to,
                                int pageNo,
                                int pageSize) {
        this(orderNo, externalOrderNo, distributorId, orderStatus, settlementHold,
                from, to, null, null, null, pageNo, pageSize);
    }
}
