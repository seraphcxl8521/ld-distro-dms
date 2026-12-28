package com.ld.dms.commission.application.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.commission.api.CommissionOutboxEvents;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionCalculatedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionReversedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionSettledPayload;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 分润域 Outbox 事件发布助手：统一构造 COMMISSION 聚合事件并序列化自包含 JSON 负载。
 */
@Component
public class CommissionOutboxSupport {

    private final ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider;
    private final ObjectMapper objectMapper;

    public CommissionOutboxSupport(ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider,
                                   ObjectMapper objectMapper) {
        this.outboxEventPublisherProvider = outboxEventPublisherProvider;
        this.objectMapper = objectMapper;
    }

    public void publishCalculated(CommissionCalculatedPayload payload) {
        publish(payload.tenantId(), payload.orderId(), CommissionOutboxEvents.COMMISSION_CALCULATED,
                payload, payload.calculatedAt());
    }

    public void publishSettled(CommissionSettledPayload payload) {
        publish(payload.tenantId(), payload.orderId(), CommissionOutboxEvents.COMMISSION_SETTLED,
                payload, payload.settledAt());
    }

    public void publishReversed(CommissionReversedPayload payload) {
        publish(payload.tenantId(), payload.reverseOrderId(), CommissionOutboxEvents.COMMISSION_REVERSED,
                payload, payload.reversedAt());
    }

    private void publish(long tenantId, long aggregateId, String eventType, Object payload, LocalDateTime occurredAt) {
        OutboxEventPublisher publisher = outboxEventPublisherProvider.getIfAvailable();
        if (publisher == null) {
            return;
        }
        OutboxEvent event = new OutboxEvent();
        event.setTenantId(tenantId);
        event.setAggregateType(CommissionOutboxEvents.AGGREGATE_TYPE_COMMISSION);
        event.setAggregateId(aggregateId);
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
