package com.ld.dms.commission.application.query;

import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;

import java.time.LocalDateTime;

/**
 * 分润明细分页查询条件：时间范围按 created_at 左闭右开 [from, to)。
 */
public record CommissionRecordQuery(Long orderId,
                                    Long beneficiaryDistributorId,
                                    CommissionStatus status,
                                    CommissionType commissionType,
                                    LocalDateTime createdFrom,
                                    LocalDateTime createdTo,
                                    Integer pageNo,
                                    Integer pageSize,
                                    String sortBy,
                                    String sortOrder) {
}
