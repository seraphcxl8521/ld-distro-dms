package com.ld.dms.commission.application.query;

import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;

import java.time.LocalDateTime;

/**
 * 分润明细分页查询条件：按 timeField（createdAt/settledAt/reversedAt，缺省 createdAt）左闭右开 [from, to) 过滤，
 * sortDir 缺省 DESC，非法 timeField/from>=to/sortBy/sortDir 抛 400。
 */
public record CommissionRecordQuery(Long orderId,
                                    Long beneficiaryDistributorId,
                                    CommissionStatus status,
                                    CommissionType commissionType,
                                    String timeField,
                                    LocalDateTime from,
                                    LocalDateTime to,
                                    Integer pageNo,
                                    Integer pageSize,
                                    String sortBy,
                                    String sortDir) {
}
