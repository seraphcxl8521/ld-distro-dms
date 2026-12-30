package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.query.SortDir;
import com.ld.dms.common.query.TimeRangeValidator;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.application.query.OrderQueryFields.ItemSortField;
import com.ld.dms.order.application.query.OrderQueryFields.OrderSortField;
import com.ld.dms.order.application.query.OrderQueryFields.OrderTimeField;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemRowEntity;
import com.ld.dms.order.infrastructure.mapper.OrderItemRowQuery;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 分销商端只读订单查询服务：仅返回归因到当前分销商的直推订单，不暴露买家标识与完整归因链。
 */
@Service
public class DistributorOrderQueryService {

    private static final DistributorOrderListQuery DEFAULT_ORDER_QUERY =
            new DistributorOrderListQuery(null, null, null, null, null, null, 1, 20);

    private final DistributionOrderMapper distributionOrderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ReverseOrderMapper reverseOrderMapper;

    public DistributorOrderQueryService(DistributionOrderMapper distributionOrderMapper,
                                        OrderItemMapper orderItemMapper,
                                        ReverseOrderMapper reverseOrderMapper) {
        this.distributionOrderMapper = distributionOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.reverseOrderMapper = reverseOrderMapper;
    }

    public PageResult<DistributorOrderSummaryView> listMyOrders(long currentDistributorId,
                                                               DistributorOrderListQuery query) {
        DistributorOrderListQuery q = query == null ? DEFAULT_ORDER_QUERY : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        Page<DistributionOrderEntity> pageResult = distributionOrderMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()),
                orderWrapper(TenantContext.requireTenantId(), currentDistributorId, q));
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<DistributionOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<DistributorOrderSummaryView> items = rows == null ? List.of()
                : rows.stream().map(OrderViewConverter::toDistributorSummary).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public long countMyOrders(long currentDistributorId, DistributorOrderListQuery query) {
        DistributorOrderListQuery q = query == null ? DEFAULT_ORDER_QUERY : query;
        Long count = distributionOrderMapper.selectCount(
                orderWrapper(TenantContext.requireTenantId(), currentDistributorId, q));
        return count == null ? 0L : count;
    }

    public List<DistributorOrderSummaryView> listMyOrdersBatch(long currentDistributorId,
                                                               DistributorOrderListQuery query,
                                                               int pageNo, int batchSize) {
        DistributorOrderListQuery q = query == null ? DEFAULT_ORDER_QUERY : query;
        OrderQueryFields.validateBatch(pageNo, batchSize);
        Page<DistributionOrderEntity> pageResult = distributionOrderMapper.selectPage(
                new Page<>(pageNo, batchSize, false),
                orderWrapper(TenantContext.requireTenantId(), currentDistributorId, q));
        List<DistributionOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return rows == null ? List.of() : rows.stream().map(OrderViewConverter::toDistributorSummary).toList();
    }

    public PageResult<OrderItemRowView> listMyOrderItems(long currentDistributorId,
                                                         DistributorOrderItemListQuery query) {
        DistributorOrderItemListQuery q = query == null
                ? new DistributorOrderItemListQuery(null, null, null, null, null, null, null, null, 1, 20)
                : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        OrderItemRowQuery rowQuery = itemRowQuery(TenantContext.requireTenantId(), currentDistributorId, q);
        Page<OrderItemRowEntity> pageResult = new Page<>(page.pageNo(), page.pageSize());
        List<OrderItemRowEntity> rows = orderItemMapper.selectItemRows(pageResult, rowQuery);
        return new PageResult<>(OrderViewConverter.toOrderItemRows(rows), pageResult.getTotal(),
                page.pageNo(), page.pageSize());
    }

    public long countMyOrderItems(long currentDistributorId, DistributorOrderItemListQuery query) {
        DistributorOrderItemListQuery q = query == null
                ? new DistributorOrderItemListQuery(null, null, null, null, null, null, null, null, 1, 20)
                : query;
        return orderItemMapper.selectItemCount(
                itemRowQuery(TenantContext.requireTenantId(), currentDistributorId, q));
    }

    public List<OrderItemRowView> listMyOrderItemsBatch(long currentDistributorId,
                                                        DistributorOrderItemListQuery query,
                                                        int pageNo, int batchSize) {
        DistributorOrderItemListQuery q = query == null
                ? new DistributorOrderItemListQuery(null, null, null, null, null, null, null, null, 1, 20)
                : query;
        OrderQueryFields.validateBatch(pageNo, batchSize);
        List<OrderItemRowEntity> rows = orderItemMapper.selectItemRows(
                new Page<>(pageNo, batchSize, false),
                itemRowQuery(TenantContext.requireTenantId(), currentDistributorId, q));
        return OrderViewConverter.toOrderItemRows(rows);
    }

    public DistributorOrderDetailView getMyOrderDetail(long currentDistributorId, long orderId) {
        long tenantId = TenantContext.requireTenantId();
        DistributionOrderEntity order = distributionOrderMapper.selectOne(new QueryWrapper<DistributionOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", orderId));
        if (order == null || !Long.valueOf(currentDistributorId).equals(order.getDistributorId())) {
            // 统一按不存在处理，避免泄露其他分销商订单是否存在
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        List<OrderItemEntity> itemRows = orderItemMapper.selectList(new QueryWrapper<OrderItemEntity>()
                .eq("tenant_id", tenantId)
                .eq("order_id", orderId)
                .orderByAsc("id"));
        List<ReverseOrderEntity> reverseRows = reverseOrderMapper.selectList(new QueryWrapper<ReverseOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq("order_id", orderId)
                .orderByDesc("created_at")
                .orderByDesc("id"));
        return new DistributorOrderDetailView(
                OrderViewConverter.toDistributorSummary(order),
                OrderViewConverter.toItems(itemRows),
                OrderViewConverter.toReverseSummaries(reverseRows,
                        order.getDistributorId() == null ? 0L : order.getDistributorId()));
    }

    private static QueryWrapper<DistributionOrderEntity> orderWrapper(long tenantId,
                                                                      long distributorId,
                                                                      DistributorOrderListQuery q) {
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        OrderTimeField timeField = OrderTimeField.resolve(q.timeField());
        OrderSortField sortField = OrderSortField.resolve(q.sortBy());
        boolean asc = SortDir.parse(q.sortDir()) == SortDir.ASC;
        return new QueryWrapper<DistributionOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq("distributor_id", distributorId)
                .eq(q.orderStatus() != null, "order_status", q.orderStatus())
                .ge(q.from() != null, timeField.column(), q.from())
                .lt(q.to() != null, timeField.column(), q.to())
                .orderBy(true, asc, sortField.column())
                .orderBy(true, asc, "id");
    }

    private static OrderItemRowQuery itemRowQuery(long tenantId,
                                                  long distributorId,
                                                  DistributorOrderItemListQuery q) {
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        OrderTimeField timeField = OrderTimeField.resolve(q.timeField());
        ItemSortField sortField = ItemSortField.resolve(q.sortBy());
        boolean asc = SortDir.parse(q.sortDir()) == SortDir.ASC;
        return new OrderItemRowQuery(
                tenantId,
                distributorId,
                null,
                null,
                q.orderStatus(),
                null,
                notBlank(q.externalSkuId()) ? q.externalSkuId().trim() : null,
                notBlank(q.externalCategoryId()) ? q.externalCategoryId().trim() : null,
                timeField.apiName(),
                q.from(),
                q.to(),
                sortField.apiName(),
                asc);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
