package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 分销商端只读订单查询服务：仅返回归因到当前分销商的直推订单，不暴露买家标识与完整归因链。
 */
@Service
public class DistributorOrderQueryService {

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
        long tenantId = TenantContext.requireTenantId();
        DistributorOrderListQuery q = query == null
                ? new DistributorOrderListQuery(null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        validateRange(q.from(), q.to());

        QueryWrapper<DistributionOrderEntity> pageWrapper = new QueryWrapper<DistributionOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq("distributor_id", currentDistributorId)
                .eq(q.orderStatus() != null, "order_status", q.orderStatus())
                .ge(q.from() != null, "created_at", q.from())
                .lt(q.to() != null, "created_at", q.to())
                .orderByDesc("created_at")
                .orderByDesc("id");
        Page<DistributionOrderEntity> pageResult = distributionOrderMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), pageWrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<DistributionOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<DistributorOrderSummaryView> items = rows == null ? List.of()
                : rows.stream().map(OrderViewConverter::toDistributorSummary).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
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
                OrderViewConverter.toReverseSummaries(reverseRows));
    }

    private static void validateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围必须满足 from < to");
        }
    }
}
