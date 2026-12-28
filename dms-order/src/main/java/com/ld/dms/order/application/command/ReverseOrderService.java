package com.ld.dms.order.application.command;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.api.OrderCommandFacade.ApplyReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CloseReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.RefundReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ReverseItemInput;
import com.ld.dms.order.api.OrderCommandFacade.ReverseOrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderSettledPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ItemAllocationPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ReverseOrderRefundedPayload;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.OrderNoGenerator;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseRefundAllocator;
import com.ld.dms.order.domain.ReverseRefundAllocator.AllocatedItemRefund;
import com.ld.dms.order.domain.ReverseRefundAllocator.RequestedItemRefund;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 逆向订单三态编排：订单行锁串行化、跳过 PROCESSING 直达 REFUNDED、确定性行级分摊、
 * 退款事件发布与结算挂起解除（同事务内到期立即结算）。
 */
@Service
public class ReverseOrderService {

    private final DistributionOrderMapper distributionOrderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ReverseOrderMapper reverseOrderMapper;
    private final OrderOutboxSupport orderOutboxSupport;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public ReverseOrderService(DistributionOrderMapper distributionOrderMapper,
                               OrderItemMapper orderItemMapper,
                               ReverseOrderMapper reverseOrderMapper,
                               OrderOutboxSupport orderOutboxSupport,
                               ObjectMapper objectMapper) {
        this(distributionOrderMapper, orderItemMapper, reverseOrderMapper,
                orderOutboxSupport, objectMapper, Clock.systemDefaultZone());
    }

    ReverseOrderService(DistributionOrderMapper distributionOrderMapper,
                        OrderItemMapper orderItemMapper,
                        ReverseOrderMapper reverseOrderMapper,
                        OrderOutboxSupport orderOutboxSupport,
                        ObjectMapper objectMapper,
                        Clock clock) {
        this.distributionOrderMapper = distributionOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.reverseOrderMapper = reverseOrderMapper;
        this.orderOutboxSupport = orderOutboxSupport;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public ReverseOrderCommandResult applyReverseOrder(ApplyReverseOrderCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "逆向命令不能为空");
        }
        requireText(command.channelCode(), "channelCode");
        requireText(command.externalOrderNo(), "externalOrderNo");
        requireText(command.externalReverseNo(), "externalReverseNo");
        if (command.reverseType() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "reverseType 不能为空");
        }
        DistributionOrderEntity order = lockOrder(command.channelCode(), command.externalOrderNo());

        ReverseOrderEntity existing = findReverse(command.externalReverseNo());
        if (existing != null) {
            if (existing.getStatus() == ReverseOrderStatus.PROCESSING) {
                if (!Objects.equals(existing.getOrderId(), order.getId())) {
                    throw new BusinessException(ErrorCode.ORDER_STATE_INVALID, "外部逆向单号已关联其他订单");
                }
                return reverseResult(existing, order, true);
            }
            // REFUNDED/CLOSED 已达终态，禁止回退至 PROCESSING
            throw new BusinessException(ErrorCode.ORDER_STATE_INVALID, "逆向单已处于终态，不允许重新申请");
        }

        validateRefundAmount(order, command.refundAmount());
        boolean hasItemDetail = command.items() != null && !command.items().isEmpty();
        List<RequestedItemRefund> requested = null;
        List<OrderItemEntity> orderItems = List.of();
        if (hasItemDetail) {
            orderItems = loadOrderItems(order.getId());
            requested = resolveRequestedItems(command.items(), orderItems);
            ReverseRefundAllocator.allocateWithOrderItems(command.refundAmount(), orderItems, requested);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        ReverseOrderEntity reverse = new ReverseOrderEntity();
        reverse.setTenantId(TenantContext.requireTenantId());
        reverse.setReverseNo(OrderNoGenerator.generateReverseNo());
        reverse.setExternalReverseNo(command.externalReverseNo());
        reverse.setOrderId(order.getId());
        reverse.setReverseType(command.reverseType());
        reverse.setStatus(ReverseOrderStatus.PROCESSING);
        reverse.setRefundAmount(command.refundAmount());
        reverse.setHasItemDetail(hasItemDetail);
        reverse.setItemsJson(hasItemDetail ? serialize(requested, "逆向单行明细") : null);
        reverse.setAppliedAt(command.appliedAt() == null ? now : command.appliedAt());
        reverse.setCreatedAt(now);
        reverse.setUpdatedAt(now);
        reverseOrderMapper.insert(reverse);

        if (order.getOrderStatus() != OrderStatus.SETTLED && order.getOrderStatus() != OrderStatus.CLOSED) {
            order.setSettlementHold(true);
            distributionOrderMapper.updateById(order);
        }
        return reverseResult(reverse, order, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public ReverseOrderCommandResult refundReverseOrder(RefundReverseOrderCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "逆向命令不能为空");
        }
        requireText(command.channelCode(), "channelCode");
        requireText(command.externalOrderNo(), "externalOrderNo");
        requireText(command.externalReverseNo(), "externalReverseNo");
        if (command.reverseType() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "reverseType 不能为空");
        }
        DistributionOrderEntity order = lockOrder(command.channelCode(), command.externalOrderNo());

        ReverseOrderEntity existing = findReverse(command.externalReverseNo());
        if (existing != null) {
            if (existing.getStatus() == ReverseOrderStatus.REFUNDED) {
                if (!Objects.equals(existing.getOrderId(), order.getId())) {
                    throw new BusinessException(ErrorCode.ORDER_STATE_INVALID, "外部逆向单号已关联其他订单");
                }
                return reverseResult(existing, order, true);
            }
            if (existing.getStatus() == ReverseOrderStatus.CLOSED) {
                throw new BusinessException(ErrorCode.ORDER_STATE_INVALID, "逆向单已关闭，不允许变为已退款");
            }
            if (!Objects.equals(existing.getOrderId(), order.getId())) {
                throw new BusinessException(ErrorCode.ORDER_STATE_INVALID, "外部逆向单号已归属其他订单");
            }
        }

        validateRefundAmount(order, command.refundAmount());
        boolean hasItemDetail = command.items() != null && !command.items().isEmpty();
        List<OrderItemEntity> orderItems = loadOrderItems(order.getId());
        List<AllocatedItemRefund> allocations;
        if (hasItemDetail) {
            List<RequestedItemRefund> requested = resolveRequestedItems(command.items(), orderItems);
            allocations = ReverseRefundAllocator.allocateWithOrderItems(
                    command.refundAmount(), orderItems, requested);
        } else {
            allocations = ReverseRefundAllocator.allocateWholeOrder(
                    command.refundAmount(), ReverseRefundAllocator.fromOrderItems(orderItems));
        }

        Map<Long, OrderItemEntity> itemsById = new HashMap<>();
        for (OrderItemEntity item : orderItems) {
            itemsById.put(item.getId(), item);
        }
        List<ItemAllocationPayload> allocationPayloads = new ArrayList<>(allocations.size());
        for (AllocatedItemRefund alloc : allocations) {
            OrderItemEntity item = itemsById.get(alloc.orderItemId());
            item.setRefundedAmount(nz(item.getRefundedAmount()) + alloc.refundAmount());
            if (hasItemDetail && alloc.refundQuantity() > 0) {
                item.setRefundedQuantity((item.getRefundedQuantity() == null ? 0 : item.getRefundedQuantity())
                        + alloc.refundQuantity());
            }
            orderItemMapper.updateById(item);
            allocationPayloads.add(new ItemAllocationPayload(
                    alloc.orderItemId(),
                    alloc.refundAmount(),
                    alloc.refundQuantity(),
                    alloc.cumRefundedAmount(),
                    alloc.itemCommissionableAmount()));
        }

        boolean orderWasSettled = order.getOrderStatus() == OrderStatus.SETTLED;
        order.setRefundedAmount(nz(order.getRefundedAmount()) + command.refundAmount());

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime refundedAt = command.refundedAt() == null ? now : command.refundedAt();
        String itemsJson = serialize(allocationPayloads, "逆向单分摊结果");
        ReverseType reverseType = existing != null && existing.getReverseType() != null
                ? existing.getReverseType() : command.reverseType();
        ReverseOrderEntity reverse;
        if (existing != null) {
            reverse = existing;
            reverse.setStatus(ReverseOrderStatus.REFUNDED);
            reverse.setRefundAmount(command.refundAmount());
            reverse.setHasItemDetail(hasItemDetail);
            reverse.setItemsJson(itemsJson);
            reverse.setRefundedAt(refundedAt);
            reverseOrderMapper.updateById(reverse);
        } else {
            reverse = new ReverseOrderEntity();
            reverse.setTenantId(TenantContext.requireTenantId());
            reverse.setReverseNo(OrderNoGenerator.generateReverseNo());
            reverse.setExternalReverseNo(command.externalReverseNo());
            reverse.setOrderId(order.getId());
            reverse.setReverseType(reverseType);
            reverse.setStatus(ReverseOrderStatus.REFUNDED);
            reverse.setRefundAmount(command.refundAmount());
            reverse.setHasItemDetail(hasItemDetail);
            reverse.setItemsJson(itemsJson);
            reverse.setAppliedAt(now);
            reverse.setRefundedAt(refundedAt);
            reverse.setCreatedAt(now);
            reverse.setUpdatedAt(now);
            reverseOrderMapper.insert(reverse);
        }

        orderOutboxSupport.publishReverseOrderRefunded(new ReverseOrderRefundedPayload(
                order.getTenantId(),
                reverse.getId(),
                reverse.getReverseNo(),
                command.externalReverseNo(),
                order.getId(),
                order.getOrderNo(),
                reverseType,
                command.refundAmount(),
                hasItemDetail,
                orderWasSettled,
                allocationPayloads,
                refundedAt));

        if (remainingProcessing(order.getId()) == 0) {
            order.setSettlementHold(false);
            advanceAfterHoldRelease(order, now, refundedAt);
        }
        distributionOrderMapper.updateById(order);
        return reverseResult(reverse, order, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public ReverseOrderCommandResult closeReverseOrder(CloseReverseOrderCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "逆向命令不能为空");
        }
        requireText(command.channelCode(), "channelCode");
        requireText(command.externalOrderNo(), "externalOrderNo");
        requireText(command.externalReverseNo(), "externalReverseNo");
        DistributionOrderEntity order = lockOrder(command.channelCode(), command.externalOrderNo());

        ReverseOrderEntity reverse = findReverse(command.externalReverseNo());
        if (reverse == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "逆向单不存在");
        }
        if (!Objects.equals(reverse.getOrderId(), order.getId())) {
            throw new BusinessException(ErrorCode.ORDER_STATE_INVALID, "外部逆向单号已关联其他订单");
        }
        if (reverse.getStatus() == ReverseOrderStatus.CLOSED) {
            return reverseResult(reverse, order, true);
        }
        if (reverse.getStatus() == ReverseOrderStatus.REFUNDED) {
            throw new BusinessException(ErrorCode.ORDER_STATE_INVALID, "逆向单已退款，不允许关闭");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime closedAt = command.closedAt() == null ? now : command.closedAt();
        reverse.setStatus(ReverseOrderStatus.CLOSED);
        reverse.setClosedAt(closedAt);
        reverseOrderMapper.updateById(reverse);
        if (remainingProcessing(order.getId()) == 0) {
            order.setSettlementHold(false);
            advanceAfterHoldRelease(order, now, closedAt);
            distributionOrderMapper.updateById(order);
        }
        return reverseResult(reverse, order, false);
    }

    private DistributionOrderEntity lockOrder(String channelCode, String externalOrderNo) {
        DistributionOrderEntity order = distributionOrderMapper
                .selectByExternalOrderNoForUpdate(channelCode, externalOrderNo);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        return order;
    }

    private ReverseOrderEntity findReverse(String externalReverseNo) {
        return reverseOrderMapper.selectOne(new QueryWrapper<ReverseOrderEntity>()
                .eq("external_reverse_no", externalReverseNo));
    }

    private List<OrderItemEntity> loadOrderItems(long orderId) {
        return orderItemMapper.selectList(new QueryWrapper<OrderItemEntity>().eq("order_id", orderId));
    }

    private long remainingProcessing(long orderId) {
        Long count = reverseOrderMapper.selectCount(new QueryWrapper<ReverseOrderEntity>()
                .eq("order_id", orderId)
                .eq("status", ReverseOrderStatus.PROCESSING));
        return count == null ? 0L : count;
    }

    private void validateRefundAmount(DistributionOrderEntity order, long refundAmount) {
        if (refundAmount <= 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "退款金额必须大于 0");
        }
        long remaining = nz(order.getCommissionableAmount()) - nz(order.getRefundedAmount());
        if (refundAmount > remaining) {
            throw new BusinessException(ErrorCode.REVERSE_AMOUNT_EXCEEDED, "退款金额超出剩余可退金额");
        }
    }

    private List<RequestedItemRefund> resolveRequestedItems(List<ReverseItemInput> inputs,
                                                            List<OrderItemEntity> orderItems) {
        List<RequestedItemRefund> requested = new ArrayList<>(inputs.size());
        for (ReverseItemInput input : inputs) {
            if (input == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "退款行明细不能为空");
            }
            long orderItemId;
            if (input.orderItemId() != null) {
                orderItemId = input.orderItemId();
                boolean exists = orderItems.stream().anyMatch(item -> Objects.equals(item.getId(), orderItemId));
                if (!exists) {
                    throw new BusinessException(ErrorCode.NOT_FOUND, "订单行不存在: " + orderItemId);
                }
            } else if (input.externalItemId() != null && !input.externalItemId().isBlank()) {
                OrderItemEntity matched = orderItems.stream()
                        .filter(item -> input.externalItemId().equals(item.getExternalItemId()))
                        .findFirst()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                                "订单行不存在: " + input.externalItemId()));
                orderItemId = matched.getId();
            } else {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "orderItemId 与 externalItemId 至少指定一个");
            }
            requested.add(new RequestedItemRefund(orderItemId, input.refundAmount(), input.refundQuantity()));
        }
        return requested;
    }

    /**
     * 挂起解除后的订单推进：未结算全退转 CLOSED（不发结算事件）；已 RECEIVED 且到期则立即结算并发布净额事件。
     */
    private void advanceAfterHoldRelease(DistributionOrderEntity order, LocalDateTime now, LocalDateTime closedAt) {
        OrderStatus status = order.getOrderStatus();
        if (status == OrderStatus.SETTLED || status == OrderStatus.CLOSED) {
            return;
        }
        if (nz(order.getRefundedAmount()) == nz(order.getCommissionableAmount())) {
            order.setOrderStatus(OrderStatus.CLOSED);
            order.setClosedAt(closedAt);
            return;
        }
        if (status == OrderStatus.RECEIVED
                && order.getExpectedSettleAt() != null
                && !order.getExpectedSettleAt().isAfter(now)) {
            order.setOrderStatus(OrderStatus.SETTLED);
            order.setSettledAt(now);
            long commissionableAmount = nz(order.getCommissionableAmount());
            long refundedAmount = nz(order.getRefundedAmount());
            orderOutboxSupport.publishOrderSettled(new DistributionOrderSettledPayload(
                    order.getTenantId(),
                    order.getId(),
                    order.getOrderNo(),
                    order.getDistributorId(),
                    commissionableAmount,
                    refundedAmount,
                    commissionableAmount - refundedAmount,
                    now));
        }
    }

    private ReverseOrderCommandResult reverseResult(ReverseOrderEntity reverse,
                                                    DistributionOrderEntity order,
                                                    boolean idempotentReplay) {
        return new ReverseOrderCommandResult(
                reverse.getId(),
                reverse.getReverseNo(),
                reverse.getStatus(),
                order.getId(),
                order.getOrderNo(),
                order.getOrderStatus(),
                idempotentReplay);
    }

    private String serialize(Object value, String label) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(label + "序列化失败", e);
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, field + " 不能为空");
        }
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }
}
