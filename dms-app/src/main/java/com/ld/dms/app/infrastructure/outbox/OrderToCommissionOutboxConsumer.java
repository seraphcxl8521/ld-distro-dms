package com.ld.dms.app.infrastructure.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.commission.application.event.OrderCreatedCommissionHandler;
import com.ld.dms.commission.application.event.OrderCreatedEventInput;
import com.ld.dms.commission.application.event.OrderSettledCommissionHandler;
import com.ld.dms.commission.application.event.OrderSettledEventInput;
import com.ld.dms.commission.application.event.ReverseOrderCommissionHandler;
import com.ld.dms.commission.application.event.ReverseOrderRefundedEventInput;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderCreatedPayload;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderSettledPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ReverseOrderRefundedPayload;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 订单域 Outbox 事件 → dms-commission 分润处理器桥接：反序列化自包含负载并转为分润模块输入模型。
 */
@Component
public class OrderToCommissionOutboxConsumer implements OutboxEventConsumer {

    private final ObjectMapper objectMapper;
    private final OrderCreatedCommissionHandler orderCreatedCommissionHandler;
    private final OrderSettledCommissionHandler orderSettledCommissionHandler;
    private final ReverseOrderCommissionHandler reverseOrderCommissionHandler;

    public OrderToCommissionOutboxConsumer(ObjectMapper objectMapper,
                                           OrderCreatedCommissionHandler orderCreatedCommissionHandler,
                                           OrderSettledCommissionHandler orderSettledCommissionHandler,
                                           ReverseOrderCommissionHandler reverseOrderCommissionHandler) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.orderCreatedCommissionHandler = Objects.requireNonNull(orderCreatedCommissionHandler, "orderCreatedCommissionHandler");
        this.orderSettledCommissionHandler = Objects.requireNonNull(orderSettledCommissionHandler, "orderSettledCommissionHandler");
        this.reverseOrderCommissionHandler = Objects.requireNonNull(reverseOrderCommissionHandler, "reverseOrderCommissionHandler");
    }

    @Override
    public boolean supports(String eventType) {
        return OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED.equals(eventType)
                || OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED.equals(eventType)
                || OrderOutboxEvents.REVERSE_ORDER_REFUNDED.equals(eventType);
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public void consume(OutboxEventEntity event) {
        String eventType = event.getEventType();
        if (OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED.equals(eventType)) {
            orderCreatedCommissionHandler.handle(toOrderCreatedInput(
                    readPayload(event, DistributionOrderCreatedPayload.class)));
        } else if (OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED.equals(eventType)) {
            orderSettledCommissionHandler.handle(toOrderSettledInput(
                    readPayload(event, DistributionOrderSettledPayload.class)));
        } else if (OrderOutboxEvents.REVERSE_ORDER_REFUNDED.equals(eventType)) {
            reverseOrderCommissionHandler.handle(toReverseOrderRefundedInput(
                    readPayload(event, ReverseOrderRefundedPayload.class)));
        } else {
            throw new IllegalArgumentException("Unsupported order eventType: " + eventType);
        }
    }

    private <T> T readPayload(OutboxEventEntity event, Class<T> payloadType) {
        try {
            return objectMapper.readValue(event.getPayloadJson(), payloadType);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Outbox 事件负载反序列化失败: eventId=" + event.getId()
                    + ", eventType=" + event.getEventType()
                    + ", payloadType=" + payloadType.getSimpleName(), e);
        }
    }

    private static OrderCreatedEventInput toOrderCreatedInput(DistributionOrderCreatedPayload payload) {
        List<OrderCreatedEventInput.OrderItemInput> items = payload.items() == null ? List.of()
                : payload.items().stream()
                        .map(item -> new OrderCreatedEventInput.OrderItemInput(
                                item.orderItemId(),
                                item.externalSkuId(),
                                item.externalCategoryId(),
                                item.quantity(),
                                item.commissionableAmount()))
                        .toList();
        List<OrderCreatedEventInput.AttributionNodeInput> chain = payload.attributionChain() == null ? List.of()
                : payload.attributionChain().stream()
                        .map(node -> new OrderCreatedEventInput.AttributionNodeInput(
                                node.distributorId(),
                                node.tierLevel()))
                        .toList();
        return new OrderCreatedEventInput(
                payload.tenantId(),
                payload.orderId(),
                payload.orderNo(),
                payload.isSelfPurchase(),
                payload.selfPurchaseEnabled(),
                items,
                chain);
    }

    private static OrderSettledEventInput toOrderSettledInput(DistributionOrderSettledPayload payload) {
        return new OrderSettledEventInput(
                payload.tenantId(),
                payload.orderId(),
                payload.orderNo(),
                payload.settledAt());
    }

    private static ReverseOrderRefundedEventInput toReverseOrderRefundedInput(ReverseOrderRefundedPayload payload) {
        List<ReverseOrderRefundedEventInput.ItemAllocationInput> allocations = payload.itemAllocations() == null
                ? List.of()
                : payload.itemAllocations().stream()
                        .map(item -> new ReverseOrderRefundedEventInput.ItemAllocationInput(
                                item.orderItemId(),
                                item.refundAmount(),
                                item.cumRefundedAmount(),
                                item.itemCommissionableAmount()))
                        .toList();
        return new ReverseOrderRefundedEventInput(
                payload.tenantId(),
                payload.reverseOrderId(),
                payload.reverseNo(),
                payload.orderId(),
                payload.refundAmount(),
                payload.hasItemDetail(),
                allocations,
                payload.refundedAt());
    }
}
