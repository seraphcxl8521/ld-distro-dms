package com.ld.dms.app.scheduler;

import com.ld.dms.app.infrastructure.mapper.OutboxEventMapper;
import com.ld.dms.app.infrastructure.outbox.OutboxEventConsumer;
import com.ld.dms.app.infrastructure.outbox.OutboxEventEntity;
import com.ld.dms.common.outbox.OutboxEvent;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * 跨租户定时派发 {@code cmn_outbox_event} 中到期 NEW 事件：按 id ASC 拉取、多消费者顺序广播、
 * 失败指数退避（最多 maxRetries 次重试），超过 maxRetries 次重试仍失败后置 FAILED。
 */
@Component
public class OutboxEventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(OutboxEventDispatcher.class);

    static final long[] BACKOFF_SECONDS = {10, 30, 120, 600, 1800};

    private final OutboxEventMapper outboxEventMapper;
    private final List<OutboxEventConsumer> consumers;
    private final OutboxDispatcherProperties properties;
    private final Clock clock;

    @Autowired
    public OutboxEventDispatcher(OutboxEventMapper outboxEventMapper,
                                 List<OutboxEventConsumer> consumers,
                                 OutboxDispatcherProperties properties) {
        this(outboxEventMapper, consumers, properties, Clock.systemDefaultZone());
    }

    OutboxEventDispatcher(OutboxEventMapper outboxEventMapper,
                          List<OutboxEventConsumer> consumers,
                          OutboxDispatcherProperties properties,
                          Clock clock) {
        this.outboxEventMapper = outboxEventMapper;
        this.consumers = consumers == null ? List.of()
                : consumers.stream().sorted(Comparator.comparingInt(OutboxEventConsumer::order)).toList();
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${dms.outbox.dispatcher.fixed-delay-ms:2000}")
    @SchedulerLock(name = "outbox_event_dispatcher", lockAtMostFor = "PT2M", lockAtLeastFor = "PT1S")
    public void scheduledDispatch() {
        if (!properties.isEnabled()) {
            return;
        }
        dispatchOnce();
    }

    public int dispatchOnce() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<OutboxEventEntity> events = outboxEventMapper.selectDueNew(now, properties.getBatchSize());
        if (events == null || events.isEmpty()) {
            return 0;
        }
        for (OutboxEventEntity event : events) {
            deliver(event, now);
        }
        return events.size();
    }

    private void deliver(OutboxEventEntity event, LocalDateTime now) {
        int retryCount = event.getRetryCount() == null ? 0 : event.getRetryCount();
        List<OutboxEventConsumer> matched = consumers.stream()
                .filter(consumer -> consumer.supports(event.getEventType()))
                .toList();
        if (matched.isEmpty()) {
            log.debug("No consumer subscribed for outbox event; marking SENT eventId={} tenantId={} eventType={}",
                    event.getId(), event.getTenantId(), event.getEventType());
            outboxEventMapper.updateDeliveryState(event.getId(), OutboxEvent.Status.SENT.name(),
                    retryCount, null, now);
            return;
        }
        try {
            for (OutboxEventConsumer consumer : matched) {
                consumer.consume(event);
            }
            outboxEventMapper.updateDeliveryState(event.getId(), OutboxEvent.Status.SENT.name(),
                    retryCount, null, now);
        } catch (Exception ex) {
            int nextRetryCount = retryCount + 1;
            if (nextRetryCount > properties.getMaxRetries()) {
                log.error("Outbox event exceeded max retries; marking FAILED eventId={} tenantId={} eventType={} "
                                + "retryCount={}",
                        event.getId(), event.getTenantId(), event.getEventType(), nextRetryCount, ex);
                outboxEventMapper.updateDeliveryState(event.getId(), OutboxEvent.Status.FAILED.name(),
                        nextRetryCount, null, now);
            } else {
                long backoffSeconds = BACKOFF_SECONDS[
                        Math.min(nextRetryCount - 1, BACKOFF_SECONDS.length - 1)];
                LocalDateTime nextRetryAt = now.plusSeconds(backoffSeconds);
                log.warn("Outbox event delivery failed; scheduling retry eventId={} tenantId={} eventType={} "
                                + "retryCount={} nextRetryAt={}",
                        event.getId(), event.getTenantId(), event.getEventType(),
                        nextRetryCount, nextRetryAt, ex);
                outboxEventMapper.updateDeliveryState(event.getId(), OutboxEvent.Status.NEW.name(),
                        nextRetryCount, nextRetryAt, now);
            }
        }
    }
}
