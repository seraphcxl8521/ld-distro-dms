package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 租户端分销订单行分页查询条件：主单筛选条件 + 可选 SKU/类目，时间维度取主单业务时间。
 */
public record TenantOrderItemListQuery(String orderNo,
                                       String externalOrderNo,
                                       Long distributorId,
                                       OrderStatus orderStatus,
                                       Boolean settlementHold,
                                       String externalSkuId,
                                       String externalCategoryId,
                                       LocalDateTime from,
                                       LocalDateTime to,
                                       String timeField,
                                       String sortBy,
                                       String sortDir,
                                       int pageNo,
                                       int pageSize) {
}
