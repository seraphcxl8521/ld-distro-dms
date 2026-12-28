package com.ld.dms.app.scheduler;

import com.ld.dms.app.infrastructure.mapper.OutboxEventMapper;
import com.ld.dms.app.infrastructure.outbox.OutboxEventConsumer;
import com.ld.dms.app.infrastructure.outbox.OutboxEventEntity;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OutboxEventDispatcherTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final OutboxEventMapper mapper = mock(OutboxEventMapper.class);
    private final Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);

    private OutboxEventDispatcher dispatcher(List<OutboxEventConsumer> consumers, OutboxDispatcherProperties props) {
        return new OutboxEventDispatcher(mapper, consumers, props, clock);
    }

    private static OutboxDispatcherProperties defaultProps() {
        return new OutboxDispatcherProperties();
    }

    private static OutboxEventEntity event(long id, String eventType) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setId(id);
        entity.setTenantId(42L);
        entity.setAggregateType("ORDER");
        entity.setAggregateId(100L + id);
        entity.setEventType(eventType);
        entity.setPayloadJson("{\"tenant_id\":42}");
        entity.setStatus("NEW");
        entity.setRetryCount(0);
        return entity;
    }

    @Test
    void pullsDueNewEventsOrderedByIdAndMarksSent() {
        OutboxEventEntity first = event(1L, "OrderPaid");
        OutboxEventEntity second = event(2L, "OrderPaid");
        when(mapper.selectDueNew(NOW, 100)).thenReturn(List.of(first, second));
        List<Long> consumedIds = new ArrayList<>();
        OutboxEventConsumer consumer = new OutboxEventConsumer() {
            @Override
            public boolean supports(String eventType) {
                return "OrderPaid".equals(eventType);
            }

            @Override
            public void consume(OutboxEventEntity event) {
                consumedIds.add(event.getId());
            }
        };

        int processed = dispatcher(List.of(consumer), defaultProps()).dispatchOnce();

        assertThat(processed).isEqualTo(2);
        assertThat(consumedIds).containsExactly(1L, 2L);
        verify(mapper).updateDeliveryState(1L, "SENT", 0, null, NOW);
        verify(mapper).updateDeliveryState(2L, "SENT", 0, null, NOW);
    }

    @Test
    void broadcastsToAllMatchingConsumersInOrder() {
        when(mapper.selectDueNew(any(), anyInt())).thenReturn(List.of(event(7L, "DistributionOrderSettled")));
        List<String> calls = new ArrayList<>();
        OutboxEventConsumer late = consumer("late", 20, calls);
        OutboxEventConsumer early = consumer("early", 10, calls);
        OutboxEventConsumer other = new OutboxEventConsumer() {
            @Override
            public boolean supports(String eventType) {
                return "OrderPaid".equals(eventType);
            }

            @Override
            public void consume(OutboxEventEntity event) {
                calls.add("other");
            }

            @Override
            public int order() {
                return 0;
            }
        };

        // Unsorted input to prove order() sorting.
        int processed = dispatcher(List.of(late, other, early), defaultProps()).dispatchOnce();

        assertThat(processed).isEqualTo(1);
        assertThat(calls).containsExactly("early", "late");
        verify(mapper).updateDeliveryState(7L, "SENT", 0, null, NOW);
    }

    @Test
    void secondConsumerFailureTriggersRetryWithFirstBackoff() {
        when(mapper.selectDueNew(any(), anyInt())).thenReturn(List.of(event(5L, "DistributionOrderSettled")));
        OutboxEventConsumer ok = consumer("ok", 0, new ArrayList<>());
        OutboxEventConsumer failing = new OutboxEventConsumer() {
            @Override
            public boolean supports(String eventType) {
                return true;
            }

            @Override
            public void consume(OutboxEventEntity event) {
                throw new IllegalStateException("boom");
            }

            @Override
            public int order() {
                return 1;
            }
        };

        dispatcher(List.of(ok, failing), defaultProps()).dispatchOnce();

        verify(mapper).updateDeliveryState(5L, "NEW", 1, NOW.plusSeconds(10), NOW);
        verify(mapper, never()).updateDeliveryState(eq(5L), eq("SENT"), anyInt(), any(), any());
    }

    @Test
    void backoffFollowsExponentialSequence() {
        long[] expectedSeconds = {10, 30, 120, 600, 1800};
        for (int retry = 0; retry < expectedSeconds.length - 1; retry++) {
            OutboxEventMapper localMapper = mock(OutboxEventMapper.class);
            OutboxEventEntity e = event(9L, "OrderPaid");
            e.setRetryCount(retry);
            when(localMapper.selectDueNew(any(), anyInt())).thenReturn(List.of(e));
            OutboxEventConsumer failing = new OutboxEventConsumer() {
                @Override
                public boolean supports(String eventType) {
                    return true;
                }

                @Override
                public void consume(OutboxEventEntity event) {
                    throw new RuntimeException("fail");
                }
            };

            new OutboxEventDispatcher(localMapper, List.of(failing), defaultProps(), clock).dispatchOnce();

            verify(localMapper).updateDeliveryState(
                    9L, "NEW", retry + 1, NOW.plusSeconds(expectedSeconds[retry]), NOW);
        }
    }

    @Test
    void marksFailedAfterMaxRetries() {
        OutboxEventEntity e = event(11L, "OrderPaid");
        e.setRetryCount(4);
        when(mapper.selectDueNew(any(), anyInt())).thenReturn(List.of(e));
        OutboxEventConsumer failing = new OutboxEventConsumer() {
            @Override
            public boolean supports(String eventType) {
                return true;
            }

            @Override
            public void consume(OutboxEventEntity event) {
                throw new RuntimeException("fail");
            }
        };

        dispatcher(List.of(failing), defaultProps()).dispatchOnce();

        verify(mapper).updateDeliveryState(11L, "FAILED", 5, null, NOW);
        verify(mapper, never()).updateDeliveryState(eq(11L), eq("NEW"), anyInt(), any(), any());
    }

    @Test
    void eventWithoutSubscribedConsumerIsMarkedSent() {
        when(mapper.selectDueNew(any(), anyInt())).thenReturn(List.of(event(13L, "DistributorActivated")));
        OutboxEventConsumer consumer = new OutboxEventConsumer() {
            @Override
            public boolean supports(String eventType) {
                return "OrderPaid".equals(eventType);
            }

            @Override
            public void consume(OutboxEventEntity event) {
                throw new AssertionError("should not be called");
            }
        };

        int processed = dispatcher(List.of(consumer), defaultProps()).dispatchOnce();

        assertThat(processed).isEqualTo(1);
        verify(mapper).updateDeliveryState(13L, "SENT", 0, null, NOW);
    }

    @Test
    void disabledDispatcherDoesNotRunScheduledEntry() {
        OutboxDispatcherProperties props = defaultProps();
        props.setEnabled(false);

        dispatcher(List.of(), props).scheduledDispatch();

        verifyNoInteractions(mapper);
    }

    @Test
    void enabledDispatcherRunsScheduledEntry() {
        when(mapper.selectDueNew(any(), anyInt())).thenReturn(List.of());

        dispatcher(List.of(), defaultProps()).scheduledDispatch();

        verify(mapper).selectDueNew(any(), eq(100));
    }

    @Test
    void annotationsMatchContract() throws NoSuchMethodException {
        Method method = OutboxEventDispatcher.class.getMethod("scheduledDispatch");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        SchedulerLock lock = method.getAnnotation(SchedulerLock.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString()).isEqualTo("${dms.outbox.dispatcher.fixed-delay-ms:2000}");
        assertThat(lock).isNotNull();
        assertThat(lock.name()).isEqualTo("outbox_event_dispatcher");
        assertThat(lock.lockAtMostFor()).isEqualTo("PT2M");
        assertThat(lock.lockAtLeastFor()).isEqualTo("PT1S");
    }

    @Test
    void defaultPropertiesMatchContract() {
        OutboxDispatcherProperties props = new OutboxDispatcherProperties();
        assertThat(props.isEnabled()).isTrue();
        assertThat(props.getFixedDelayMs()).isEqualTo(2000);
        assertThat(props.getBatchSize()).isEqualTo(100);
        assertThat(props.getMaxRetries()).isEqualTo(5);
    }

    private static OutboxEventConsumer consumer(String name, int order, List<String> calls) {
        return new OutboxEventConsumer() {
            @Override
            public boolean supports(String eventType) {
                return "DistributionOrderSettled".equals(eventType);
            }

            @Override
            public void consume(OutboxEventEntity event) {
                calls.add(name);
            }

            @Override
            public int order() {
                return order;
            }
        };
    }
}
