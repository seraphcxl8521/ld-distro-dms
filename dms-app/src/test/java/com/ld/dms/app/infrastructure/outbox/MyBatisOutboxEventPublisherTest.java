package com.ld.dms.app.infrastructure.outbox;

import com.ld.dms.app.infrastructure.mapper.OutboxEventMapper;
import com.ld.dms.common.outbox.OutboxEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class MyBatisOutboxEventPublisherTest {

    private final OutboxEventMapper mapper = mock(OutboxEventMapper.class);
    private final MyBatisOutboxEventPublisher publisher = new MyBatisOutboxEventPublisher(mapper);

    @Test
    void mapsAllFieldsAndDefaultsAndWritesBackGeneratedId() {
        LocalDateTime nextRetryAt = LocalDateTime.of(2026, 12, 28, 10, 0);
        doAnswer(invocation -> {
            OutboxEventEntity entity = invocation.getArgument(0);
            entity.setId(1001L);
            return 1;
        }).when(mapper).insert(any(OutboxEventEntity.class));

        OutboxEvent event = validEvent();
        event.setNextRetryAt(nextRetryAt);

        publisher.publish(event);

        ArgumentCaptor<OutboxEventEntity> captor = ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(mapper).insert(captor.capture());
        OutboxEventEntity entity = captor.getValue();
        assertThat(entity.getTenantId()).isEqualTo(42L);
        assertThat(entity.getAggregateType()).isEqualTo("DISTRIBUTOR");
        assertThat(entity.getAggregateId()).isEqualTo(88L);
        assertThat(entity.getEventType()).isEqualTo("DistributorActivated");
        assertThat(entity.getPayloadJson()).isEqualTo("{\"tenant_id\":42}");
        assertThat(entity.getStatus()).isEqualTo("NEW");
        assertThat(entity.getRetryCount()).isEqualTo(0);
        assertThat(entity.getNextRetryAt()).isEqualTo(nextRetryAt);
        assertThat(event.getId()).isEqualTo(1001L);
    }

    @Test
    void mapsExplicitStatusAndRetryCountAndKeepsExistingId() {
        OutboxEvent event = validEvent();
        event.setId(77L);
        event.setStatus(OutboxEvent.Status.FAILED);
        event.setRetryCount(3);

        publisher.publish(event);

        ArgumentCaptor<OutboxEventEntity> captor = ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(mapper).insert(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("FAILED");
        assertThat(captor.getValue().getRetryCount()).isEqualTo(3);
        assertThat(event.getId()).isEqualTo(77L);
    }

    @Test
    void rejectsNullEvent() {
        assertThatThrownBy(() -> publisher.publish(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("event");
        verify(mapper, never()).insert(any(OutboxEventEntity.class));
    }

    @Test
    void rejectsMissingRequiredFields() {
        OutboxEvent noTenant = validEvent();
        noTenant.setTenantId(null);
        assertInvalid(() -> publisher.publish(noTenant), "tenantId");

        OutboxEvent noAggregateType = validEvent();
        noAggregateType.setAggregateType(" ");
        assertInvalid(() -> publisher.publish(noAggregateType), "aggregateType");

        OutboxEvent noAggregateId = validEvent();
        noAggregateId.setAggregateId(null);
        assertInvalid(() -> publisher.publish(noAggregateId), "aggregateId");

        OutboxEvent noEventType = validEvent();
        noEventType.setEventType(null);
        assertInvalid(() -> publisher.publish(noEventType), "eventType");

        OutboxEvent noPayload = validEvent();
        noPayload.setPayloadJson(null);
        assertInvalid(() -> publisher.publish(noPayload), "payloadJson");

        verify(mapper, never()).insert(any(OutboxEventEntity.class));
    }

    private static void assertInvalid(Runnable call, String field) {
        assertThatThrownBy(call::run)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(field);
    }

    private static OutboxEvent validEvent() {
        OutboxEvent event = new OutboxEvent();
        event.setTenantId(42L);
        event.setAggregateType("DISTRIBUTOR");
        event.setAggregateId(88L);
        event.setEventType("DistributorActivated");
        event.setPayloadJson("{\"tenant_id\":42}");
        return event;
    }
}
