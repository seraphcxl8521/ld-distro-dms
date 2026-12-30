package com.ld.dms.order.application.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.util.Arrays;
import java.util.stream.Collectors;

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
        ORDER_ID("orderId", "id"),
        CREATED_AT("createdAt", "created_at"),
        PAID_AT("paidAt", "paid_at"),
        SHIPPED_AT("shippedAt", "shipped_at"),
        RECEIVED_AT("receivedAt", "received_at"),
        EXPECTED_SETTLE_AT("expectedSettleAt", "expected_settle_at"),
        SETTLED_AT("settledAt", "settled_at"),
        CLOSED_AT("closedAt", "closed_at"),
        ORDER_NO("orderNo", "order_no"),
        EXTERNAL_ORDER_NO("externalOrderNo", "external_order_no"),
        CHANNEL_CODE("channelCode", "channel_code"),
        DISTRIBUTOR_ID("distributorId", "distributor_id"),
        IS_SELF_PURCHASE("isSelfPurchase", "is_self_purchase"),
        TOTAL_PAID_AMOUNT("totalPaidAmount", "total_paid_amount"),
        FREIGHT_AMOUNT("freightAmount", "freight_amount"),
        COMMISSIONABLE_AMOUNT("commissionableAmount", "commissionable_amount"),
        REFUNDED_AMOUNT("refundedAmount", "refunded_amount"),
        ORDER_STATUS("orderStatus", "order_status"),
        SETTLEMENT_HOLD("settlementHold", "settlement_hold");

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
            throw new BusinessException(ErrorCode.BAD_REQUEST, "sortBy 仅支持 " + Arrays.stream(values())
                    .map(field -> field.apiName).collect(Collectors.joining("、")));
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
        ITEM_ID("itemId"),
        ORDER_NO("orderNo"),
        EXTERNAL_ORDER_NO("externalOrderNo"),
        CHANNEL_CODE("channelCode"),
        DISTRIBUTOR_ID("distributorId"),
        ORDER_STATUS("orderStatus"),
        EXTERNAL_ITEM_ID("externalItemId"),
        EXTERNAL_SKU_ID("externalSkuId"),
        EXTERNAL_CATEGORY_ID("externalCategoryId"),
        SKU_NAME("skuName"),
        QUANTITY("quantity"),
        PAID_AMOUNT("paidAmount"),
        COMMISSIONABLE_AMOUNT("commissionableAmount"),
        REFUNDED_QUANTITY("refundedQuantity"),
        REFUNDED_AMOUNT("refundedAmount");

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
            throw new BusinessException(ErrorCode.BAD_REQUEST, "sortBy 仅支持 " + Arrays.stream(values())
                    .map(field -> field.apiName).collect(Collectors.joining("、")));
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
        REVERSE_ORDER_ID("reverseOrderId", "id"),
        APPLIED_AT("appliedAt", "applied_at"),
        REFUNDED_AT("refundedAt", "refunded_at"),
        CLOSED_AT("closedAt", "closed_at"),
        REVERSE_NO("reverseNo", "reverse_no"),
        EXTERNAL_REVERSE_NO("externalReverseNo", "external_reverse_no"),
        ORDER_ID("orderId", "order_id"),
        REVERSE_TYPE("reverseType", "reverse_type"),
        STATUS("status", "status"),
        REFUND_AMOUNT("refundAmount", "refund_amount"),
        HAS_ITEM_DETAIL("hasItemDetail", "has_item_detail");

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
            throw new BusinessException(ErrorCode.BAD_REQUEST, "sortBy 仅支持 " + Arrays.stream(values())
                    .map(field -> field.apiName).collect(Collectors.joining("、")));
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
