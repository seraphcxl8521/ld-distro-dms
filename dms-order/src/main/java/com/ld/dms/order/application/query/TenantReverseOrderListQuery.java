package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;

import java.time.LocalDateTime;

/**
 * 租户端逆向订单分页查询条件：timeField/from/to 按业务时间左闭右开 [from, to)，sortBy/sortDir 走白名单。
 */
public record TenantReverseOrderListQuery(String reverseNo,
                                          String externalReverseNo,
                                          Long orderId,
                                          ReverseOrderStatus status,
                                          ReverseType reverseType,
                                          LocalDateTime from,
                                          LocalDateTime to,
                                          String timeField,
                                          String sortBy,
                                          String sortDir,
                                          int pageNo,
                                          int pageSize) {

    public TenantReverseOrderListQuery(String reverseNo,
                                       String externalReverseNo,
                                       Long orderId,
                                       ReverseOrderStatus status,
                                       ReverseType reverseType,
                                       LocalDateTime from,
                                       LocalDateTime to,
                                       int pageNo,
                                       int pageSize) {
        this(reverseNo, externalReverseNo, orderId, status, reverseType,
                from, to, null, null, null, pageNo, pageSize);
    }
}
