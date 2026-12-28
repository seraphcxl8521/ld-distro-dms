package com.ld.dms.order.application.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

/**
 * 订单域查询时间维度与排序字段的服务端白名单：API 名称到物理列静态映射，非法值返回 400。
 */
final class OrderQueryFields {

    static final int MAX_BATCH_SIZE = 1000;

    private OrderQueryFields() {
    }

    enum OrderTimeField {
        CREATED_AT("createdAt", "created_at"),
        PAID_AT("paidAt", "paid_at"),
        SHIPPED_AT("shippedAt", "shipped_at"),
        RECEIVED_AT("receivedAt", "received_at"),
        EXPECTED_SETTLE_AT("expectedSettleAt", "expected_settle_at"),
        SETTLED_AT("settledAt", "settled_at"),
        CLOSED_AT("closedAt", "closed_at");

        private final String apiName;
        private final String column;

        OrderTimeField(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        String apiName() {
            return apiName;
        }

        String column() {
            return column;
        }

        static OrderTimeField resolve(String raw) {
            if (raw == null || raw.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = raw.trim();
            for (OrderTimeField field : values()) {
                if (field.apiName.equals(trimmed)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "timeField 仅支持 createdAt、paidAt、shippedAt、receivedAt、expectedSettleAt、settledAt、closedAt");
        }
    }

    enum OrderSortField {
        CREATED_AT("createdAt", "created_at"),
        PAID_AT("paidAt", "paid_at"),
        SHIPPED_AT("shippedAt", "shipped_at"),
        RECEIVED_AT("receivedAt", "received_at"),
        EXPECTED_SETTLE_AT("expectedSettleAt", "expected_settle_at"),
        SETTLED_AT("settledAt", "settled_at"),
        CLOSED_AT("closedAt", "closed_at"),
        TOTAL_PAID_AMOUNT("totalPaidAmount", "total_paid_amount"),
        COMMISSIONABLE_AMOUNT("commissionableAmount", "commissionable_amount");

        private final String apiName;
        private final String column;

        OrderSortField(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        String column() {
            return column;
        }

        static OrderSortField resolve(String raw) {
            if (raw == null || raw.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = raw.trim();
            for (OrderSortField field : values()) {
                if (field.apiName.equals(trimmed)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "sortBy 仅支持 createdAt、paidAt、shippedAt、receivedAt、expectedSettleAt、settledAt、closedAt、"
                            + "totalPaidAmount、commissionableAmount");
        }
    }

    enum ItemSortField {
        CREATED_AT("createdAt"),
        PAID_AT("paidAt"),
        SHIPPED_AT("shippedAt"),
        RECEIVED_AT("receivedAt"),
        EXPECTED_SETTLE_AT("expectedSettleAt"),
        SETTLED_AT("settledAt"),
        CLOSED_AT("closedAt"),
        PAID_AMOUNT("paidAmount"),
        COMMISSIONABLE_AMOUNT("commissionableAmount");

        private final String apiName;

        ItemSortField(String apiName) {
            this.apiName = apiName;
        }

        String apiName() {
            return apiName;
        }

        static ItemSortField resolve(String raw) {
            if (raw == null || raw.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = raw.trim();
            for (ItemSortField field : values()) {
                if (field.apiName.equals(trimmed)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "sortBy 仅支持 createdAt、paidAt、shippedAt、receivedAt、expectedSettleAt、settledAt、closedAt、"
                            + "paidAmount、commissionableAmount");
        }
    }

    enum ReverseTimeField {
        CREATED_AT("createdAt", "created_at"),
        APPLIED_AT("appliedAt", "applied_at"),
        REFUNDED_AT("refundedAt", "refunded_at"),
        CLOSED_AT("closedAt", "closed_at");

        private final String apiName;
        private final String column;

        ReverseTimeField(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        String column() {
            return column;
        }

        static ReverseTimeField resolve(String raw) {
            if (raw == null || raw.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = raw.trim();
            for (ReverseTimeField field : values()) {
                if (field.apiName.equals(trimmed)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "timeField 仅支持 createdAt、appliedAt、refundedAt、closedAt");
        }
    }

    enum ReverseSortField {
        CREATED_AT("createdAt", "created_at"),
        APPLIED_AT("appliedAt", "applied_at"),
        REFUNDED_AT("refundedAt", "refunded_at"),
        CLOSED_AT("closedAt", "closed_at"),
        REFUND_AMOUNT("refundAmount", "refund_amount");

        private final String apiName;
        private final String column;

        ReverseSortField(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        String column() {
            return column;
        }

        static ReverseSortField resolve(String raw) {
            if (raw == null || raw.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = raw.trim();
            for (ReverseSortField field : values()) {
                if (field.apiName.equals(trimmed)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "sortBy 仅支持 createdAt、appliedAt、refundedAt、closedAt、refundAmount");
        }
    }

    static void validateBatch(int pageNo, int batchSize) {
        if (pageNo < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (batchSize < 1 || batchSize > MAX_BATCH_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "batchSize 必须在 1 到 1000 之间");
        }
    }
}
