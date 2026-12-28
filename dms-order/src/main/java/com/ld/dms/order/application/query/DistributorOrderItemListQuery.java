package com.ld.dms.order.application.query;

import com.ld.dms.order.domain.OrderStatus;

import java.time.LocalDateTime;

/**
 * 分销商端分销订单行分页查询条件：强制限定当前分销商，时间维度取主单业务时间。
 */
public record DistributorOrderItemListQuery(OrderStatus orderStatus,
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
