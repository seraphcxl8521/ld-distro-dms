package com.ld.dms.order.application.command;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.api.OrderCommandFacade;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderReceivedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderShippedCommand;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderSettledPayload;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 正向履约状态机（单调递增、允许跳级、幂等忽略过期事件）与单订单结算服务。
 */
@Service
public class OrderFulfillmentService {

    private final DistributionOrderMapper distributionOrderMapper;
    private final ReverseOrderMapper reverseOrderMapper;
    private final TenantQueryFacade tenantQueryFacade;
    private final ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public OrderFulfillmentService(DistributionOrderMapper distributionOrderMapper,
                                   ReverseOrderMapper reverseOrderMapper,
                                   TenantQueryFacade tenantQueryFacade,
                                   ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider,
                                   ObjectMapper objectMapper) {
        this(distributionOrderMapper, reverseOrderMapper, tenantQueryFacade,
                outboxEventPublisherProvider, objectMapper, Clock.systemDefaultZone());
    }

    OrderFulfillmentService(DistributionOrderMapper distributionOrderMapper,
                            ReverseOrderMapper reverseOrderMapper,
                            TenantQueryFacade tenantQueryFacade,
                            ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider,
                            ObjectMapper objectMapper,
                            Clock clock) {
        this.distributionOrderMapper = distributionOrderMapper;
        this.reverseOrderMapper = reverseOrderMapper;
        this.tenantQueryFacade = tenantQueryFacade;
        this.outboxEventPublisherProvider = outboxEventPublisherProvider;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderCommandResult markShipped(MarkOrderShippedCommand command) {
        DistributionOrderEntity order = lockByExternalOrderNo(command.channelCode(), command.externalOrderNo());
        OrderStatus status = order.getOrderStatus();
        if (status == OrderStatus.PAID) {
            order.setOrderStatus(OrderStatus.SHIPPED);
            order.setShippedAt(command.shippedAt() == null ? LocalDateTime.now(clock) : command.shippedAt());
            distributionOrderMapper.updateById(order);
            return result(order, false);
        }
        // SHIPPED/RECEIVED/SETTLED/CLOSED：过期或重复事件幂等忽略，不回退状态
        return result(order, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderCommandResult markReceived(MarkOrderReceivedCommand command) {
        DistributionOrderEntity order = lockByExternalOrderNo(command.channelCode(), command.externalOrderNo());
        OrderStatus status = order.getOrderStatus();
        if (status == OrderStatus.PAID || status == OrderStatus.SHIPPED) {
            LocalDateTime receivedAt = command.receivedAt() == null
                    ? LocalDateTime.now(clock) : command.receivedAt();
            int windowDays = tenantQueryFacade.settlementWindowDays(TenantContext.requireTenantId());
            order.setOrderStatus(OrderStatus.RECEIVED);
            order.setReceivedAt(receivedAt);
            order.setExpectedSettleAt(receivedAt.plusDays(windowDays));
            distributionOrderMapper.updateById(order);
            return result(order, false);
        }
        // RECEIVED/SETTLED/CLOSED：不重算 expectedSettleAt
        return result(order, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderCommandResult markCompleted(MarkOrderCompletedCommand command) {
        DistributionOrderEntity order = lockByExternalOrderNo(command.channelCode(), command.externalOrderNo());
        OrderStatus status = order.getOrderStatus();
        if (status == OrderStatus.SETTLED || status == OrderStatus.CLOSED) {
            return result(order, true);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime receivedAt = command.receivedAt() == null ? now : command.receivedAt();
        if (hasProcessingReverse(order.getId())) {
            if (status == OrderStatus.PAID || status == OrderStatus.SHIPPED) {
                order.setOrderStatus(OrderStatus.RECEIVED);
            }
            if (order.getReceivedAt() == null) {
                order.setReceivedAt(receivedAt);
            }
            order.setExpectedSettleAt(now);
            order.setSettlementHold(true);
            distributionOrderMapper.updateById(order);
            return result(order, false);
        }
        if (order.getReceivedAt() == null) {
            order.setReceivedAt(receivedAt);
        }
        if (order.getExpectedSettleAt() == null) {
            order.setExpectedSettleAt(now);
        }
        order.setOrderStatus(OrderStatus.SETTLED);
        order.setSettlementHold(false);
        order.setSettledAt(now);
        distributionOrderMapper.updateById(order);
        publishSettled(order, now);
        return result(order, false);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public boolean settleOrderInNewTx(long tenantId, long orderId) {
        TenantContext.setTenantId(tenantId);
        try {
            DistributionOrderEntity order = distributionOrderMapper.selectByIdForUpdate(orderId);
            if (order == null || order.getTenantId() == null || order.getTenantId() != tenantId) {
                return false;
            }
            LocalDateTime now = LocalDateTime.now(clock);
            if (order.getOrderStatus() != OrderStatus.RECEIVED
                    || Boolean.TRUE.equals(order.getSettlementHold())
                    || order.getExpectedSettleAt() == null
                    || order.getExpectedSettleAt().isAfter(now)) {
                return false;
            }
            if (hasProcessingReverse(orderId)) {
                order.setSettlementHold(true);
                distributionOrderMapper.updateById(order);
                return false;
            }
            order.setOrderStatus(OrderStatus.SETTLED);
            order.setSettledAt(now);
            distributionOrderMapper.updateById(order);
            publishSettled(order, now);
            return true;
        } finally {
            TenantContext.clear();
        }
    }

    public List<DistributionOrderMapper.SettlementCandidate> findDueCandidates(int batchSize) {
        return distributionOrderMapper.selectDueForSettlement(LocalDateTime.now(clock), batchSize);
    }

    private DistributionOrderEntity lockByExternalOrderNo(String channelCode, String externalOrderNo) {
        DistributionOrderEntity order = distributionOrderMapper
                .selectByExternalOrderNoForUpdate(channelCode, externalOrderNo);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        return order;
    }

    private boolean hasProcessingReverse(long orderId) {
        Long count = reverseOrderMapper.selectCount(new QueryWrapper<ReverseOrderEntity>()
                .eq("order_id", orderId)
                .eq("status", ReverseOrderStatus.PROCESSING));
        return count != null && count > 0;
    }

    private OrderCommandResult result(DistributionOrderEntity order, boolean idempotentReplay) {
        return new OrderCommandResult(order.getId(), order.getOrderNo(), order.getOrderStatus(), idempotentReplay);
    }

    private void publishSettled(DistributionOrderEntity order, LocalDateTime settledAt) {
        OutboxEventPublisher publisher = outboxEventPublisherProvider.getIfAvailable();
        if (publisher == null) {
            return;
        }
        long commissionableAmount = order.getCommissionableAmount() == null ? 0L : order.getCommissionableAmount();
        long refundedAmount = order.getRefundedAmount() == null ? 0L : order.getRefundedAmount();
        DistributionOrderSettledPayload payload = new DistributionOrderSettledPayload(
                order.getTenantId(),
                order.getId(),
                order.getOrderNo(),
                order.getDistributorId(),
                commissionableAmount,
                refundedAmount,
                commissionableAmount - refundedAmount,
                settledAt);
        OutboxEvent event = new OutboxEvent();
        event.setTenantId(order.getTenantId());
        event.setAggregateType(OrderOutboxEvents.AGGREGATE_TYPE_ORDER);
        event.setAggregateId(order.getId());
        event.setEventType(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        event.setPayloadJson(serialize(payload));
        event.setStatus(OutboxEvent.Status.NEW);
        event.setRetryCount(0);
        event.setCreatedAt(settledAt);
        event.setUpdatedAt(settledAt);
        publisher.publish(event);
    }

    private String serialize(DistributionOrderSettledPayload payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("DistributionOrderSettled 事件序列化失败", e);
        }
    }
}
