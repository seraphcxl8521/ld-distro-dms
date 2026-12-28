package com.ld.dms.commission.application.query;

import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;

import java.time.LocalDateTime;

/**
 * 分润冲正流水分页查询条件：timeField 仅支持 createdAt，左闭右开 [from, to)，sortDir 缺省 DESC，
 * 非法 timeField/from>=to/sortBy/sortDir 抛 400。
 */
public record CommissionReversalQuery(Long orderId,
                                      Long reverseOrderId,
                                      Long beneficiaryDistributorId,
                                      ReversalSourceStatus sourceStatus,
                                      String timeField,
                                      LocalDateTime from,
                                      LocalDateTime to,
                                      Integer pageNo,
                                      Integer pageSize,
                                      String sortBy,
                                      String sortDir) {
}
