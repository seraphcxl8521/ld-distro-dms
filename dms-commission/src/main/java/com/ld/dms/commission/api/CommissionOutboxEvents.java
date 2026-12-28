package com.ld.dms.commission.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 分润域下游 Outbox 事件契约：按订单/逆向单聚合发布，供结算账本与后续消费者消费。
 */
public final class CommissionOutboxEvents {

    public static final String AGGREGATE_TYPE_COMMISSION = "COMMISSION";
    public static final String COMMISSION_CALCULATED = "CommissionCalculated";
    public static final String COMMISSION_SETTLED = "CommissionSettled";
    public static final String COMMISSION_REVERSED = "CommissionReversed";

    private CommissionOutboxEvents() {
    }

    public record CommissionCalculatedPayload(long tenantId,
                                              long orderId,
                                              String orderNo,
                                              List<CommissionLedgerItem> items,
                                              LocalDateTime calculatedAt) {

        public CommissionCalculatedPayload {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    public record CommissionSettledPayload(long tenantId,
                                           long orderId,
                                           String orderNo,
                                           List<CommissionLedgerItem> items,
                                           LocalDateTime settledAt) {

        public CommissionSettledPayload {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    public record CommissionReversedPayload(long tenantId,
                                            long reverseOrderId,
                                            String reverseNo,
                                            long orderId,
                                            List<ReversalLedgerItem> items,
                                            LocalDateTime reversedAt) {

        public CommissionReversedPayload {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    public record CommissionLedgerItem(long commissionRecordId,
                                       long beneficiaryDistributorId,
                                       long amount) {
    }

    public record ReversalLedgerItem(long reversalId,
                                     long commissionRecordId,
                                     long beneficiaryDistributorId,
                                     long reversalAmount,
                                     String sourceStatus) {
    }
}
