package com.ld.dms.order.api;

import com.ld.dms.order.domain.ReverseType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单域自包含 Outbox 事件负载契约：下游消费者仅依赖 payload_json 即可完成算佣、结算、冲正与晋升。
 */
public final class OrderOutboxEvents {

    public static final String DISTRIBUTION_ORDER_CREATED = "DistributionOrderCreated";
    public static final String DISTRIBUTION_ORDER_SETTLED = "DistributionOrderSettled";
    public static final String REVERSE_ORDER_REFUNDED = "ReverseOrderRefunded";
    public static final String AGGREGATE_TYPE_ORDER = "ORDER";

    private OrderOutboxEvents() {
    }

    public record DistributionOrderCreatedPayload(long tenantId,
                                                  long orderId,
                                                  String orderNo,
                                                  String externalOrderNo,
                                                  String channelCode,
                                                  long directDistributorId,
                                                  boolean isSelfPurchase,
                                                  boolean selfPurchaseEnabled,
                                                  long totalPaidAmount,
                                                  long freightAmount,
                                                  long commissionableAmount,
                                                  List<ItemPayload> items,
                                                  List<AttributionNodePayload> attributionChain,
                                                  LocalDateTime createdAt) {
    }

    public record ItemPayload(long orderItemId,
                              String externalItemId,
                              String externalSkuId,
                              String externalCategoryId,
                              String skuName,
                              int quantity,
                              long paidAmount,
                              long commissionableAmount) {
    }

    public record AttributionNodePayload(long distributorId,
                                         int level,
                                         Long tierId,
                                         int tierLevel,
                                         String status) {
    }

    public record DistributionOrderSettledPayload(long tenantId,
                                                   long orderId,
                                                   String orderNo,
                                                   long directDistributorId,
                                                   long commissionableAmount,
                                                   long refundedAmount,
                                                   long netSettledAmount,
                                                   LocalDateTime settledAt) {
    }

    public record ReverseOrderRefundedPayload(long tenantId,
                                               long reverseOrderId,
                                               String reverseNo,
                                               String externalReverseNo,
                                               long orderId,
                                               String orderNo,
                                               ReverseType reverseType,
                                               long refundAmount,
                                               boolean hasItemDetail,
                                               boolean orderWasSettled,
                                               List<ItemAllocationPayload> itemAllocations,
                                               LocalDateTime refundedAt) {
    }

    public record ItemAllocationPayload(long orderItemId,
                                        long refundAmount,
                                        int refundQuantity,
                                        long cumRefundedAmount,
                                        long itemCommissionableAmount) {
    }
}
