package com.ld.dms.order.application.command;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderCreatedPayload;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderSettledPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ReverseOrderRefundedPayload;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 订单域 Outbox 事件发布助手：统一构造 ORDER 聚合事件并序列化自包含 JSON 负载。
 */
@Component
public class OrderOutboxSupport {

    private final ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider;
    private final ObjectMapper objectMapper;

    public OrderOutboxSupport(ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider,
                              ObjectMapper objectMapper) {
        this.outboxEventPublisherProvider = outboxEventPublisherProvider;
        this.objectMapper = objectMapper;
    }

    public void publishOrderCreated(DistributionOrderCreatedPayload payload) {
        publish(payload.tenantId(), payload.orderId(), OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED,
                payload, payload.createdAt());
    }

    public void publishOrderSettled(DistributionOrderSettledPayload payload) {
        publish(payload.tenantId(), payload.orderId(), OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED,
                payload, payload.settledAt());
    }

    public void publishReverseOrderRefunded(ReverseOrderRefundedPayload payload) {
        publish(payload.tenantId(), payload.orderId(), OrderOutboxEvents.REVERSE_ORDER_REFUNDED,
                payload, payload.refundedAt());
    }

    private void publish(long tenantId, long orderId, String eventType, Object payload, LocalDateTime occurredAt) {
        OutboxEventPublisher publisher = outboxEventPublisherProvider.getIfAvailable();
        if (publisher == null) {
            return;
        }
        OutboxEvent event = new OutboxEvent();
        event.setTenantId(tenantId);
        event.setAggregateType(OrderOutboxEvents.AGGREGATE_TYPE_ORDER);
        event.setAggregateId(orderId);
        event.setEventType(eventType);
        event.setPayloadJson(serialize(eventType, payload));
        event.setStatus(OutboxEvent.Status.NEW);
        event.setRetryCount(0);
        LocalDateTime timestamp = occurredAt == null ? LocalDateTime.now() : occurredAt;
        event.setCreatedAt(timestamp);
        event.setUpdatedAt(timestamp);
        publisher.publish(event);
    }

    private String serialize(String eventType, Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(eventType + " 事件序列化失败", e);
        }
    }
}
