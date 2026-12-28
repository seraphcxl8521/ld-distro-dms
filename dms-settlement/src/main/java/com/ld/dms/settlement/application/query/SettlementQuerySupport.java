package com.ld.dms.settlement.application.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * 结算查询白名单与导出批次参数校验：timeField/sortBy 仅允许枚举内的字段，映射为固定列名后参数化查询。
 */
final class SettlementQuerySupport {

    static final int MAX_BATCH_SIZE = 1_000;

    private SettlementQuerySupport() {
    }

    interface Column {
        String apiName();

        String column();

        boolean timeField();
    }

    enum LedgerField implements Column {
        CREATED_AT("createdAt", "created_at", true),
        DELTA_AMOUNT("deltaAmount", "delta_amount", false);

        private final String apiName;
        private final String column;
        private final boolean timeField;

        LedgerField(String apiName, String column, boolean timeField) {
            this.apiName = apiName;
            this.column = column;
            this.timeField = timeField;
        }

        @Override
        public String apiName() {
            return apiName;
        }

        @Override
        public String column() {
            return column;
        }

        @Override
        public boolean timeField() {
            return timeField;
        }
    }

    enum WithdrawalField implements Column {
        CREATED_AT("createdAt", "created_at", true),
        REVIEWED_AT("reviewedAt", "reviewed_at", true),
        PAID_AT("paidAt", "paid_at", true),
        TERMINATED_AT("terminatedAt", "terminated_at", true),
        APPLY_AMOUNT("applyAmount", "apply_amount", false),
        ACTUAL_AMOUNT("actualAmount", "actual_amount", false);

        private final String apiName;
        private final String column;
        private final boolean timeField;

        WithdrawalField(String apiName, String column, boolean timeField) {
            this.apiName = apiName;
            this.column = column;
            this.timeField = timeField;
        }

        @Override
        public String apiName() {
            return apiName;
        }

        @Override
        public String column() {
            return column;
        }

        @Override
        public boolean timeField() {
            return timeField;
        }
    }

    enum PayoutField implements Column {
        CREATED_AT("createdAt", "created_at", true),
        PAID_AT("paidAt", "paid_at", true),
        FAILED_AT("failedAt", "failed_at", true),
        AMOUNT("amount", "amount", false);

        private final String apiName;
        private final String column;
        private final boolean timeField;

        PayoutField(String apiName, String column, boolean timeField) {
            this.apiName = apiName;
            this.column = column;
            this.timeField = timeField;
        }

        @Override
        public String apiName() {
            return apiName;
        }

        @Override
        public String column() {
            return column;
        }

        @Override
        public boolean timeField() {
            return timeField;
        }
    }

    static <E extends Enum<E> & Column> String resolveTimeField(String raw, E[] values) {
        return resolve(raw, values, "timeField", true);
    }

    static <E extends Enum<E> & Column> String resolveSortBy(String raw, E[] values) {
        return resolve(raw, values, "sortBy", false);
    }

    static void validateBatch(int pageNo, int batchSize) {
        if (pageNo < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (batchSize < 1 || batchSize > MAX_BATCH_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "batchSize 必须在 1 到 1000 之间");
        }
    }

    private static <E extends Enum<E> & Column> String resolve(String raw, E[] values,
                                                              String paramName, boolean timeOnly) {
        String key = raw == null || raw.isBlank() ? values[0].apiName() : raw.trim();
        for (E value : values) {
            if ((!timeOnly || value.timeField()) && value.apiName().equals(key)) {
                return value.column();
            }
        }
        String supported = Arrays.stream(values)
                .filter(value -> !timeOnly || value.timeField())
                .map(Column::apiName)
                .collect(Collectors.joining("、"));
        throw new BusinessException(ErrorCode.BAD_REQUEST, paramName + " 仅支持 " + supported);
    }
}
