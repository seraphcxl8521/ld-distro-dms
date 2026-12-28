package com.ld.dms.app.infrastructure.outbox;

import com.ld.dms.app.infrastructure.mapper.OutboxEventMapper;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 基于 MyBatis-Plus 的本地事务事件持久化实现。
 */
@Component
public class MyBatisOutboxEventPublisher implements OutboxEventPublisher {

    private final OutboxEventMapper outboxEventMapper;

    public MyBatisOutboxEventPublisher(OutboxEventMapper outboxEventMapper) {
        this.outboxEventMapper = outboxEventMapper;
    }

    @Override
    public void publish(OutboxEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event must not be null");
        }
        requireNonNull(event.getTenantId(), "tenantId");
        requireNonBlank(event.getAggregateType(), "aggregateType");
        requireNonNull(event.getAggregateId(), "aggregateId");
        requireNonBlank(event.getEventType(), "eventType");
        requireNonBlank(event.getPayloadJson(), "payloadJson");

        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setTenantId(event.getTenantId());
        entity.setAggregateType(event.getAggregateType());
        entity.setAggregateId(event.getAggregateId());
        entity.setEventType(event.getEventType());
        entity.setPayloadJson(event.getPayloadJson());
        entity.setStatus(event.getStatus() != null ? event.getStatus().name() : OutboxEvent.Status.NEW.name());
        entity.setRetryCount(event.getRetryCount() != null ? event.getRetryCount() : 0);
        entity.setNextRetryAt(event.getNextRetryAt());

        outboxEventMapper.insert(entity);

        if (event.getId() == null) {
            event.setId(entity.getId());
        }
        if (event.getCreatedAt() == null) {
            event.setCreatedAt(entity.getCreatedAt());
        }
        if (event.getUpdatedAt() == null) {
            event.setUpdatedAt(entity.getUpdatedAt());
        }
    }

    private static void requireNonNull(Object value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
    }

    private static void requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
    }
}
