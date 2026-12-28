package com.ld.dms.commission.application.query;

import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionReversalEntity;

import java.util.List;

/**
 * 分润实体到只读视图的转换。
 */
final class CommissionViewConverter {

    private CommissionViewConverter() {
    }

    static CommissionRecordView toRecord(CommissionRecordEntity entity) {
        return new CommissionRecordView(
                longValue(entity.getId()),
                longValue(entity.getOrderId()),
                longValue(entity.getOrderItemId()),
                longValue(entity.getBeneficiaryDistributorId()),
                entity.getCommissionType(),
                intValue(entity.getDepthLevel()),
                longValue(entity.getCommissionableAmount()),
                intValue(entity.getRateBps()),
                longValue(entity.getCommissionAmount()),
                longValue(entity.getReversedAmount()),
                entity.getStatus(),
                entity.getSettledAt(),
                entity.getReversedAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    static CommissionReversalView toReversal(CommissionReversalEntity entity) {
        return new CommissionReversalView(
                longValue(entity.getId()),
                longValue(entity.getReverseOrderId()),
                longValue(entity.getOrderId()),
                longValue(entity.getOrderItemId()),
                longValue(entity.getCommissionRecordId()),
                longValue(entity.getBeneficiaryDistributorId()),
                longValue(entity.getReversalAmount()),
                entity.getSourceStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    static List<CommissionReversalView> toReversals(List<CommissionReversalEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(CommissionViewConverter::toReversal).toList();
    }

    private static long longValue(Long value) {
        return value == null ? 0L : value;
    }

    private static int intValue(Integer value) {
        return value == null ? 0 : value;
    }
}
