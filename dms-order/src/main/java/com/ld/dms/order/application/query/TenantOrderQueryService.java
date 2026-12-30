package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.query.SortDir;
import com.ld.dms.common.query.TimeRangeValidator;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.application.query.OrderQueryFields.OrderSortField;
import com.ld.dms.order.application.query.OrderQueryFields.OrderTimeField;
import com.ld.dms.order.application.query.OrderQueryFields.ReverseSortField;
import com.ld.dms.order.application.query.OrderQueryFields.ReverseTimeField;
import com.ld.dms.order.domain.AttributionSnapshotEntity;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.infrastructure.mapper.AttributionSnapshotMapper;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemRowEntity;
import com.ld.dms.order.infrastructure.mapper.OrderItemRowQuery;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 租户端只读订单查询服务：所有查询强制限定当前 TenantContext 租户。
 */
@Service
public class TenantOrderQueryService {

    private static final TenantOrderListQuery DEFAULT_ORDER_QUERY =
            new TenantOrderListQuery(null, null, null, null, null, null, null, null, null, null, 1, 20);
    private static final TenantReverseOrderListQuery DEFAULT_REVERSE_QUERY =
            new TenantReverseOrderListQuery(null, null, null, null, null, null, null, null, null, null, 1, 20);

    private final DistributionOrderMapper distributionOrderMapper;
    private final OrderItemMapper orderItemMapper;
    private final AttributionSnapshotMapper attributionSnapshotMapper;
    private final ReverseOrderMapper reverseOrderMapper;
    private final ObjectMapper objectMapper;

    public TenantOrderQueryService(DistributionOrderMapper distributionOrderMapper,
                                   OrderItemMapper orderItemMapper,
                                   AttributionSnapshotMapper attributionSnapshotMapper,
                                   ReverseOrderMapper reverseOrderMapper,
                                   ObjectMapper objectMapper) {
        this.distributionOrderMapper = distributionOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.attributionSnapshotMapper = attributionSnapshotMapper;
        this.reverseOrderMapper = reverseOrderMapper;
        this.objectMapper = objectMapper;
    }

    public PageResult<OrderSummaryView> listOrders(TenantOrderListQuery query) {
        return listOrders(query, true);
    }

    public PageResult<OrderSummaryView> listOrders(TenantOrderListQuery query, boolean searchCount) {
        TenantOrderListQuery q = query == null ? DEFAULT_ORDER_QUERY : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        long tenantId = TenantContext.requireTenantId();
        QueryWrapper<DistributionOrderEntity> wrapper = orderWrapper(tenantId, q);
        Page<DistributionOrderEntity> pageResult = distributionOrderMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<DistributionOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<OrderSummaryView> items = rows == null ? List.of()
                : rows.stream().map(OrderViewConverter::toOrderSummary).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public long countOrders(TenantOrderListQuery query) {
        TenantOrderListQuery q = query == null ? DEFAULT_ORDER_QUERY : query;
        Long count = distributionOrderMapper.selectCount(orderWrapper(TenantContext.requireTenantId(), q));
        return count == null ? 0L : count;
    }

    public List<OrderSummaryView> listOrdersBatch(TenantOrderListQuery query, int pageNo, int batchSize) {
        TenantOrderListQuery q = query == null ? DEFAULT_ORDER_QUERY : query;
        OrderQueryFields.validateBatch(pageNo, batchSize);
        Page<DistributionOrderEntity> pageResult = distributionOrderMapper.selectPage(
                new Page<>(pageNo, batchSize, false), orderWrapper(TenantContext.requireTenantId(), q));
        List<DistributionOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return rows == null ? List.of() : rows.stream().map(OrderViewConverter::toOrderSummary).toList();
    }

    public PageResult<OrderItemRowView> listOrderItems(TenantOrderItemListQuery query) {
        return listOrderItems(query, true);
    }

    public PageResult<OrderItemRowView> listOrderItems(TenantOrderItemListQuery query, boolean searchCount) {
        TenantOrderItemListQuery q = query == null
                ? new TenantOrderItemListQuery(null, null, null, null, null, null, null,
                        null, null, null, null, null, 1, 20)
                : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        OrderItemRowQuery rowQuery = itemRowQuery(TenantContext.requireTenantId(), q);
        Page<OrderItemRowEntity> pageResult = new Page<>(page.pageNo(), page.pageSize(), searchCount);
        List<OrderItemRowEntity> rows = orderItemMapper.selectItemRows(pageResult, rowQuery);
        return new PageResult<>(OrderViewConverter.toOrderItemRows(rows), pageResult.getTotal(),
                page.pageNo(), page.pageSize());
    }

    public long countOrderItems(TenantOrderItemListQuery query) {
        TenantOrderItemListQuery q = query == null
                ? new TenantOrderItemListQuery(null, null, null, null, null, null, null,
                        null, null, null, null, null, 1, 20)
                : query;
        return orderItemMapper.selectItemCount(itemRowQuery(TenantContext.requireTenantId(), q));
    }

    public List<OrderItemRowView> listOrderItemsBatch(TenantOrderItemListQuery query, int pageNo, int batchSize) {
        TenantOrderItemListQuery q = query == null
                ? new TenantOrderItemListQuery(null, null, null, null, null, null, null,
                        null, null, null, null, null, 1, 20)
                : query;
        OrderQueryFields.validateBatch(pageNo, batchSize);
        List<OrderItemRowEntity> rows = orderItemMapper.selectItemRows(
                new Page<>(pageNo, batchSize, false), itemRowQuery(TenantContext.requireTenantId(), q));
        return OrderViewConverter.toOrderItemRows(rows);
    }

    public ReverseOrderSummaryView getReverseOrder(long reverseOrderId) {
        long tenantId = TenantContext.requireTenantId();
        ReverseOrderEntity entity = reverseOrderMapper.selectOne(new QueryWrapper<ReverseOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", reverseOrderId));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "逆向订单不存在");
        }
        DistributionOrderEntity order = distributionOrderMapper.selectOne(
                new QueryWrapper<DistributionOrderEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", entity.getOrderId()));
        long distributorId = order == null || order.getDistributorId() == null ? 0L : order.getDistributorId();
        return OrderViewConverter.toReverseSummary(entity, distributorId);
    }

    public OrderItemRowView getOrderItem(long itemId) {
        long tenantId = TenantContext.requireTenantId();
        OrderItemRowEntity row = orderItemMapper.selectItemRowById(tenantId, itemId);
        if (row == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单行不存在");
        }
        return OrderViewConverter.toOrderItemRow(row);
    }

    public OrderDetailView getOrderDetail(long orderId) {
        long tenantId = TenantContext.requireTenantId();
        DistributionOrderEntity order = distributionOrderMapper.selectOne(new QueryWrapper<DistributionOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", orderId));
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        List<OrderItemEntity> itemRows = orderItemMapper.selectList(new QueryWrapper<OrderItemEntity>()
                .eq("tenant_id", tenantId)
                .eq("order_id", orderId)
                .orderByAsc("id"));
        AttributionSnapshotEntity snapshot = attributionSnapshotMapper.selectOne(
                new QueryWrapper<AttributionSnapshotEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("order_id", orderId));
        List<ReverseOrderEntity> reverseRows = reverseOrderMapper.selectList(new QueryWrapper<ReverseOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq("order_id", orderId)
                .orderByDesc("created_at")
                .orderByDesc("id"));
        return new OrderDetailView(
                OrderViewConverter.toOrderSummary(order),
                OrderViewConverter.toItems(itemRows),
                OrderViewConverter.toAttributionSnapshot(snapshot, objectMapper),
                OrderViewConverter.toReverseSummaries(reverseRows,
                        order.getDistributorId() == null ? 0L : order.getDistributorId()));
    }

    public PageResult<ReverseOrderSummaryView> listReverseOrders(TenantReverseOrderListQuery query) {
        return listReverseOrders(query, true);
    }

    public PageResult<ReverseOrderSummaryView> listReverseOrders(TenantReverseOrderListQuery query,
                                                                 boolean searchCount) {
        TenantReverseOrderListQuery q = query == null ? DEFAULT_REVERSE_QUERY : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        long tenantId = TenantContext.requireTenantId();
        Page<ReverseOrderEntity> pageResult = reverseOrderMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount),
                reverseWrapper(tenantId, q));
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<ReverseOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(toReverseSummaries(tenantId, rows),
                totalCount, page.pageNo(), page.pageSize());
    }

    public long countReverseOrders(TenantReverseOrderListQuery query) {
        TenantReverseOrderListQuery q = query == null ? DEFAULT_REVERSE_QUERY : query;
        Long count = reverseOrderMapper.selectCount(reverseWrapper(TenantContext.requireTenantId(), q));
        return count == null ? 0L : count;
    }

    public List<ReverseOrderSummaryView> listReverseOrdersBatch(TenantReverseOrderListQuery query,
                                                               int pageNo, int batchSize) {
        TenantReverseOrderListQuery q = query == null ? DEFAULT_REVERSE_QUERY : query;
        OrderQueryFields.validateBatch(pageNo, batchSize);
        long tenantId = TenantContext.requireTenantId();
        Page<ReverseOrderEntity> pageResult = reverseOrderMapper.selectPage(
                new Page<>(pageNo, batchSize, false), reverseWrapper(tenantId, q));
        List<ReverseOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return toReverseSummaries(tenantId, rows);
    }

    private List<ReverseOrderSummaryView> toReverseSummaries(long tenantId, List<ReverseOrderEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Set<Long> orderIds = rows.stream()
                .map(ReverseOrderEntity::getOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Long> distributorByOrderId = Map.of();
        if (!orderIds.isEmpty()) {
            List<DistributionOrderEntity> orders = distributionOrderMapper.selectList(
                    new QueryWrapper<DistributionOrderEntity>()
                            .eq("tenant_id", tenantId)
                            .in("id", orderIds));
            if (orders != null) {
                distributorByOrderId = orders.stream()
                        .filter(order -> order.getId() != null && order.getDistributorId() != null)
                        .collect(Collectors.toMap(DistributionOrderEntity::getId,
                                DistributionOrderEntity::getDistributorId, (first, second) -> first));
            }
        }
        return OrderViewConverter.toReverseSummaries(rows, distributorByOrderId);
    }

    private static QueryWrapper<DistributionOrderEntity> orderWrapper(long tenantId, TenantOrderListQuery q) {
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        OrderTimeField timeField = OrderTimeField.resolve(q.timeField());
        OrderSortField sortField = OrderSortField.resolve(q.sortBy());
        boolean asc = SortDir.parse(q.sortDir()) == SortDir.ASC;
        return new QueryWrapper<DistributionOrderEntity>()
                .eq("tenant_id", tenantId)
                .like(notBlank(q.orderNo()), "order_no", trim(q.orderNo()))
                .like(notBlank(q.externalOrderNo()), "external_order_no", trim(q.externalOrderNo()))
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.orderStatus() != null, "order_status", q.orderStatus())
                .eq(q.settlementHold() != null, "settlement_hold", q.settlementHold())
                .ge(q.from() != null, timeField.column(), q.from())
                .lt(q.to() != null, timeField.column(), q.to())
                .orderBy(true, asc, sortField.column())
                .orderBy(true, asc, "id");
    }

    private static QueryWrapper<ReverseOrderEntity> reverseWrapper(long tenantId, TenantReverseOrderListQuery q) {
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        ReverseTimeField timeField = ReverseTimeField.resolve(q.timeField());
        ReverseSortField sortField = ReverseSortField.resolve(q.sortBy());
        boolean asc = SortDir.parse(q.sortDir()) == SortDir.ASC;
        return new QueryWrapper<ReverseOrderEntity>()
                .eq("tenant_id", tenantId)
                .like(notBlank(q.reverseNo()), "reverse_no", trim(q.reverseNo()))
                .like(notBlank(q.externalReverseNo()), "external_reverse_no", trim(q.externalReverseNo()))
                .eq(q.orderId() != null, "order_id", q.orderId())
                .eq(q.status() != null, "status", q.status())
                .eq(q.reverseType() != null, "reverse_type", q.reverseType())
                .ge(q.from() != null, timeField.column(), q.from())
                .lt(q.to() != null, timeField.column(), q.to())
                .orderBy(true, asc, sortField.column())
                .orderBy(true, asc, "id");
    }

    private static OrderItemRowQuery itemRowQuery(long tenantId, TenantOrderItemListQuery q) {
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        OrderTimeField timeField = OrderTimeField.resolve(q.timeField());
        OrderQueryFields.ItemSortField sortField = OrderQueryFields.ItemSortField.resolve(q.sortBy());
        boolean asc = SortDir.parse(q.sortDir()) == SortDir.ASC;
        return new OrderItemRowQuery(
                tenantId,
                q.distributorId(),
                notBlank(q.orderNo()) ? trim(q.orderNo()) : null,
                notBlank(q.externalOrderNo()) ? trim(q.externalOrderNo()) : null,
                q.orderStatus(),
                q.settlementHold(),
                notBlank(q.externalSkuId()) ? trim(q.externalSkuId()) : null,
                notBlank(q.externalCategoryId()) ? trim(q.externalCategoryId()) : null,
                timeField.apiName(),
                q.from(),
                q.to(),
                sortField.apiName(),
                asc);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
