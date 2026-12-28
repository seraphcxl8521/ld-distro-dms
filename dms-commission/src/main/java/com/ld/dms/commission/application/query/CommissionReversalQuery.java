package com.ld.dms.commission.application.query;

import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;

import java.time.LocalDateTime;

/**
 * 分润冲正流水分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record CommissionReversalQuery(Long orderId,
                                      Long reverseOrderId,
                                      Long beneficiaryDistributorId,
                                      ReversalSourceStatus sourceStatus,
                                      LocalDateTime createdFrom,
                                      LocalDateTime createdTo,
                                      Integer pageNo,
                                      Integer pageSize,
                                      String sortBy,
                                      String sortOrder) {
}
