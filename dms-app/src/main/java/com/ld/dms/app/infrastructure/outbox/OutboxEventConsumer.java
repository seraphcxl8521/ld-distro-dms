package com.ld.dms.app.infrastructure.outbox;

/**
 * Outbox 事件消费者：按事件类型匹配并处理 {@code cmn_outbox_event} 行，由 {@code OutboxEventDispatcher} 广播调用。
 */
public interface OutboxEventConsumer {

    boolean supports(String eventType);

    void consume(OutboxEventEntity event);

    default int order() {
        return 0;
    }
}
