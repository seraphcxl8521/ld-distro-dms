package com.ld.dms.order.infrastructure.mapper;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 订单行联主单查询条件：timeField/sortBy 已由应用层白名单解析为 API 名称，SQL 仅做静态分支映射。
 */
public record OrderItemRowQuery(long tenantId,
                                Long distributorId,
                                String orderNo,
                                String externalOrderNo,
                                OrderStatus orderStatus,
                                Boolean settlementHold,
                                String externalSkuId,
                                String externalCategoryId,
                                String timeField,
                                LocalDateTime from,
                                LocalDateTime to,
                                String sortBy,
                                boolean asc) {
}
