package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.domain.AttributionSnapshotEntity;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.infrastructure.mapper.AttributionSnapshotMapper;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 租户端只读订单查询服务：所有查询强制限定当前 TenantContext 租户。
 */
@Service
public class TenantOrderQueryService {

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
        long tenantId = TenantContext.requireTenantId();
        TenantOrderListQuery q = query == null
                ? new TenantOrderListQuery(null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        validateRange(q.from(), q.to());

        QueryWrapper<DistributionOrderEntity> pageWrapper = new QueryWrapper<DistributionOrderEntity>()
                .eq("tenant_id", tenantId)
                .like(notBlank(q.orderNo()), "order_no", trim(q.orderNo()))
                .like(notBlank(q.externalOrderNo()), "external_order_no", trim(q.externalOrderNo()))
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.orderStatus() != null, "order_status", q.orderStatus())
                .eq(q.settlementHold() != null, "settlement_hold", q.settlementHold())
                .ge(q.from() != null, "created_at", q.from())
                .lt(q.to() != null, "created_at", q.to())
                .orderByDesc("created_at")
                .orderByDesc("id");
        Page<DistributionOrderEntity> pageResult = distributionOrderMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), pageWrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<DistributionOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<OrderSummaryView> items = rows == null ? List.of()
                : rows.stream().map(OrderViewConverter::toOrderSummary).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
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
                OrderViewConverter.toReverseSummaries(reverseRows));
    }

    public PageResult<ReverseOrderSummaryView> listReverseOrders(TenantReverseOrderListQuery query) {
        long tenantId = TenantContext.requireTenantId();
        TenantReverseOrderListQuery q = query == null
                ? new TenantReverseOrderListQuery(null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        validateRange(q.from(), q.to());

        QueryWrapper<ReverseOrderEntity> pageWrapper = new QueryWrapper<ReverseOrderEntity>()
                .eq("tenant_id", tenantId)
                .like(notBlank(q.reverseNo()), "reverse_no", trim(q.reverseNo()))
                .like(notBlank(q.externalReverseNo()), "external_reverse_no", trim(q.externalReverseNo()))
                .eq(q.orderId() != null, "order_id", q.orderId())
                .eq(q.status() != null, "status", q.status())
                .eq(q.reverseType() != null, "reverse_type", q.reverseType())
                .ge(q.from() != null, "created_at", q.from())
                .lt(q.to() != null, "created_at", q.to())
                .orderByDesc("created_at")
                .orderByDesc("id");
        Page<ReverseOrderEntity> pageResult = reverseOrderMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), pageWrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<ReverseOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<ReverseOrderSummaryView> items = OrderViewConverter.toReverseSummaries(rows);
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    private static void validateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围必须满足 from < to");
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
