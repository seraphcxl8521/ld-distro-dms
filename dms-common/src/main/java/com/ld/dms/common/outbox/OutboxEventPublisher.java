package com.ld.dms.common.outbox;

/**
 * Outbox 事件发布扩展点：由业务模块在本地事务内写入事件表，由独立投递任务异步发送。
 */
public interface OutboxEventPublisher {

    void publish(OutboxEvent event);
}
