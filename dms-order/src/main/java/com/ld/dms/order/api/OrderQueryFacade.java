package com.ld.dms.order.api;

import com.ld.dms.common.page.PageResult;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 分销订单只读查询对外 Facade：所有方法显式传入租户并强制租户隔离，
 * 默认不暴露买家标识等 PII，仅提供只读查询，不包含任何写操作或解密入口。
 */
public interface OrderQueryFacade {

    /** 单页上限，防止只读工具一次拉取过量数据。 */
    int MAX_PAGE_SIZE = 50;

    boolean existsByExternalOrderNo(long tenantId, String channelCode, String externalOrderNo);

    /**
     * 分页检索分销订单：支持订单状态、结算挂起状态、分销商与创建时间范围 [from, to)。
     */
    PageResult<OrderSummary> searchOrders(long tenantId, OrderSearchQuery query);

    /**
     * 查询单笔订单详情：含订单行、固化归因快照、预计结算时间与关联逆向单。
     */
    OrderDetail getOrderDetail(long tenantId, long orderId);

    /**
     * 分页检索逆向订单及关联原单摘要，辅助排查 PROCESSING 结算挂起；时间范围按逆向单创建时间 [from, to)。
     */
    PageResult<ReverseOrderSummary> searchReverseOrders(long tenantId, ReverseOrderSearchQuery query);

    /**
     * 统计当前租户处理中（PROCESSING）逆向单数量。
     */
    long countProcessingReverseOrders(long tenantId);

    /**
     * 统计当前租户结算挂起（settlement_hold = true）订单数量。
     */
    long countSettlementHoldOrders(long tenantId);

    record OrderSearchQuery(OrderStatus orderStatus,
                            Boolean settlementHold,
                            Long distributorId,
                            LocalDateTime from,
                            LocalDateTime to,
                            Integer pageNo,
                            Integer pageSize) {
    }

    record ReverseOrderSearchQuery(ReverseOrderStatus status,
                                   Long orderId,
                                   LocalDateTime from,
                                   LocalDateTime to,
                                   Integer pageNo,
                                   Integer pageSize) {
    }

    record OrderSummary(long orderId,
                        String orderNo,
                        String externalOrderNo,
                        String channelCode,
                        long distributorId,
                        Boolean isSelfPurchase,
                        long totalPaidAmount,
                        long freightAmount,
                        long commissionableAmount,
                        long refundedAmount,
                        OrderStatus orderStatus,
                        Boolean settlementHold,
                        LocalDateTime paidAt,
                        LocalDateTime shippedAt,
                        LocalDateTime receivedAt,
                        LocalDateTime expectedSettleAt,
                        LocalDateTime settledAt,
                        LocalDateTime closedAt,
                        LocalDateTime createdAt) {
    }

    record OrderItem(long orderItemId,
                     long orderId,
                     String externalItemId,
                     String externalSkuId,
                     String externalCategoryId,
                     String skuName,
                     int quantity,
                     long paidAmount,
                     long commissionableAmount,
                     int refundedQuantity,
                     long refundedAmount,
                     LocalDateTime createdAt) {
    }

    record AttributionNode(long distributorId,
                           int level,
                           Long tierId,
                           int tierLevel,
                           String status) {
    }

    record AttributionSnapshot(long snapshotId,
                               long orderId,
                               long directDistributorId,
                               Boolean selfPurchaseEnabled,
                               String ruleVersion,
                               List<AttributionNode> chain,
                               LocalDateTime createdAt) {

        public AttributionSnapshot {
            chain = chain == null ? List.of() : List.copyOf(chain);
        }
    }

    record ReverseOrderSummary(long reverseOrderId,
                               String reverseNo,
                               String externalReverseNo,
                               long orderId,
                               String orderNo,
                               long distributorId,
                               OrderStatus orderStatus,
                               Boolean settlementHold,
                               LocalDateTime expectedSettleAt,
                               ReverseType reverseType,
                               ReverseOrderStatus status,
                               long refundAmount,
                               boolean hasItemDetail,
                               LocalDateTime appliedAt,
                               LocalDateTime refundedAt,
                               LocalDateTime closedAt,
                               LocalDateTime createdAt) {
    }

    record OrderDetail(OrderSummary order,
                       List<OrderItem> items,
                       AttributionSnapshot attributionSnapshot,
                       List<ReverseOrderSummary> reverseOrders) {

        public OrderDetail {
            items = items == null ? List.of() : List.copyOf(items);
            reverseOrders = reverseOrders == null ? List.of() : List.copyOf(reverseOrders);
        }
    }
}
