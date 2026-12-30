package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 订单只读查询对外 Facade：显式绑定租户上下文，分页强制上限 50，默认不暴露买家标识等 PII。
 */
@Service
public class OrderQueryFacadeImpl implements OrderQueryFacade {

    private static final int DEFAULT_PAGE_NO = 1;
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final DistributionOrderMapper distributionOrderMapper;
    private final TenantOrderQueryService tenantOrderQueryService;

    public OrderQueryFacadeImpl(DistributionOrderMapper distributionOrderMapper,
                                TenantOrderQueryService tenantOrderQueryService) {
        this.distributionOrderMapper = distributionOrderMapper;
        this.tenantOrderQueryService = tenantOrderQueryService;
    }

    @Override
    public boolean existsByExternalOrderNo(long tenantId, String channelCode, String externalOrderNo) {
        requireTenant(tenantId);
        if (channelCode == null || channelCode.isBlank() || externalOrderNo == null || externalOrderNo.isBlank()) {
            return false;
        }
        return TenantContext.runInTenant(tenantId, () -> {
            Long count = distributionOrderMapper.selectCount(new QueryWrapper<DistributionOrderEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("channel_code", channelCode)
                    .eq("external_order_no", externalOrderNo));
            return count != null && count > 0;
        });
    }

    @Override
    public PageResult<OrderSummary> searchOrders(long tenantId, OrderSearchQuery query) {
        requireTenant(tenantId);
        OrderSearchQuery q = query == null
                ? new OrderSearchQuery(null, null, null, null, null, null, null) : query;
        int pageNo = q.pageNo() == null ? DEFAULT_PAGE_NO : q.pageNo();
        int pageSize = q.pageSize() == null ? DEFAULT_PAGE_SIZE : q.pageSize();
        validatePage(pageNo, pageSize);
        return TenantContext.runInTenant(tenantId, () -> {
            PageResult<OrderSummaryView> page = tenantOrderQueryService.listOrders(new TenantOrderListQuery(
                    null, null, q.distributorId(), q.orderStatus(), q.settlementHold(),
                    q.from(), q.to(), pageNo, pageSize));
            List<OrderSummary> items = page.items().stream().map(OrderQueryFacadeImpl::toOrderSummary).toList();
            return new PageResult<>(items, page.total(), page.pageNo(), page.pageSize());
        });
    }

    @Override
    public OrderDetail getOrderDetail(long tenantId, long orderId) {
        requireTenant(tenantId);
        return TenantContext.runInTenant(tenantId, () -> {
            OrderDetailView view = tenantOrderQueryService.getOrderDetail(orderId);
            OrderSummary summary = toOrderSummary(view.order());
            return new OrderDetail(
                    summary,
                    view.items().stream().map(OrderQueryFacadeImpl::toOrderItem).toList(),
                    toAttributionSnapshot(view.attributionSnapshot()),
                    view.reverseOrders().stream()
                            .map(reverse -> toReverseSummary(reverse, summary.orderNo(),
                                    summary.orderStatus(), summary.settlementHold(), summary.expectedSettleAt()))
                            .toList());
        });
    }

    @Override
    public PageResult<ReverseOrderSummary> searchReverseOrders(long tenantId, ReverseOrderSearchQuery query) {
        requireTenant(tenantId);
        ReverseOrderSearchQuery q = query == null
                ? new ReverseOrderSearchQuery(null, null, null, null, null, null) : query;
        int pageNo = q.pageNo() == null ? DEFAULT_PAGE_NO : q.pageNo();
        int pageSize = q.pageSize() == null ? DEFAULT_PAGE_SIZE : q.pageSize();
        validatePage(pageNo, pageSize);
        return TenantContext.runInTenant(tenantId, () -> {
            PageResult<ReverseOrderSummaryView> page = tenantOrderQueryService.listReverseOrders(
                    new TenantReverseOrderListQuery(null, null, q.orderId(), q.status(), null,
                            q.from(), q.to(), pageNo, pageSize));
            Map<Long, DistributionOrderEntity> ordersById = loadOrders(tenantId, page.items());
            List<ReverseOrderSummary> items = page.items().stream()
                    .map(reverse -> {
                        DistributionOrderEntity order = ordersById.get(reverse.orderId());
                        return toReverseSummary(reverse,
                                order == null ? null : order.getOrderNo(),
                                order == null ? null : order.getOrderStatus(),
                                order == null ? null : order.getSettlementHold(),
                                order == null ? null : order.getExpectedSettleAt());
                    })
                    .toList();
            return new PageResult<>(items, page.total(), page.pageNo(), page.pageSize());
        });
    }

    @Override
    public long countProcessingReverseOrders(long tenantId) {
        requireTenant(tenantId);
        return TenantContext.runInTenant(tenantId, () -> tenantOrderQueryService.countReverseOrders(
                new TenantReverseOrderListQuery(null, null, null, ReverseOrderStatus.PROCESSING, null,
                        null, null, DEFAULT_PAGE_NO, DEFAULT_PAGE_SIZE)));
    }

    @Override
    public long countSettlementHoldOrders(long tenantId) {
        requireTenant(tenantId);
        return TenantContext.runInTenant(tenantId, () -> tenantOrderQueryService.countOrders(
                new TenantOrderListQuery(null, null, null, null, true,
                        null, null, DEFAULT_PAGE_NO, DEFAULT_PAGE_SIZE)));
    }

    private Map<Long, DistributionOrderEntity> loadOrders(long tenantId, List<ReverseOrderSummaryView> rows) {
        Set<Long> orderIds = rows.stream()
                .map(ReverseOrderSummaryView::orderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        List<DistributionOrderEntity> orders = distributionOrderMapper.selectList(
                new QueryWrapper<DistributionOrderEntity>()
                        .eq("tenant_id", tenantId)
                        .in("id", orderIds));
        if (orders == null) {
            return Map.of();
        }
        return orders.stream()
                .filter(order -> order.getId() != null)
                .collect(Collectors.toMap(DistributionOrderEntity::getId, order -> order, (first, second) -> first));
    }

    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "tenantId 必须大于 0");
        }
    }

    private static void validatePage(int pageNo, int pageSize) {
        if (pageNo < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageSize 必须在 1 到 50 之间");
        }
    }

    private static OrderSummary toOrderSummary(OrderSummaryView view) {
        return new OrderSummary(
                view.orderId(),
                view.orderNo(),
                view.externalOrderNo(),
                view.channelCode(),
                view.distributorId(),
                view.isSelfPurchase(),
                view.totalPaidAmount(),
                view.freightAmount(),
                view.commissionableAmount(),
                view.refundedAmount(),
                view.orderStatus(),
                view.settlementHold(),
                view.paidAt(),
                view.shippedAt(),
                view.receivedAt(),
                view.expectedSettleAt(),
                view.settledAt(),
                view.closedAt(),
                view.createdAt());
    }

    private static OrderItem toOrderItem(OrderItemView view) {
        return new OrderItem(
                view.orderItemId(),
                view.orderId(),
                view.externalItemId(),
                view.externalSkuId(),
                view.externalCategoryId(),
                view.skuName(),
                view.quantity(),
                view.paidAmount(),
                view.commissionableAmount(),
                view.refundedQuantity(),
                view.refundedAmount(),
                view.createdAt());
    }

    private static AttributionSnapshot toAttributionSnapshot(AttributionSnapshotView view) {
        if (view == null) {
            return null;
        }
        return new AttributionSnapshot(
                view.snapshotId(),
                view.orderId(),
                view.directDistributorId(),
                view.selfPurchaseEnabled(),
                view.ruleVersion(),
                view.chain().stream()
                        .map(node -> new AttributionNode(
                                node.distributorId(),
                                node.level(),
                                node.tierId(),
                                node.tierLevel(),
                                node.status()))
                        .toList(),
                view.createdAt());
    }

    private static ReverseOrderSummary toReverseSummary(ReverseOrderSummaryView view,
                                                        String orderNo,
                                                        OrderStatus orderStatus,
                                                        Boolean settlementHold,
                                                        LocalDateTime expectedSettleAt) {
        return new ReverseOrderSummary(
                view.reverseOrderId(),
                view.reverseNo(),
                view.externalReverseNo(),
                view.orderId(),
                orderNo,
                view.distributorId(),
                orderStatus,
                settlementHold,
                expectedSettleAt,
                view.reverseType(),
                view.status(),
                view.refundAmount(),
                view.hasItemDetail(),
                view.appliedAt(),
                view.refundedAt(),
                view.closedAt(),
                view.createdAt());
    }
}
