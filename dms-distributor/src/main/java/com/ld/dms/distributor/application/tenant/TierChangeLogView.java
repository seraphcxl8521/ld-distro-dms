package com.ld.dms.distributor.application.tenant;

import com.ld.dms.distributor.domain.TierChangeType;

import java.time.LocalDateTime;

/**
 * 等级变更历史视图（自动晋升与人工调级）。
 */
public record TierChangeLogView(long id,
                                long distributorId,
                                Long oldTierId,
                                Long newTierId,
                                TierChangeType changeType,
                                Long triggerOrderId,
                                String reason,
                                Long operatorId,
                                LocalDateTime createdAt) {
}
