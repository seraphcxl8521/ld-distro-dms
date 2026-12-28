package com.ld.dms.common.outbox;

/**
 * 通用事件消费幂等端口：按租户、消费者分组与事件键去重，首次消费返回 true，重复消费返回 false。
 */
public interface EventConsumeIdempotencyPort {

    boolean tryAcquire(long tenantId, String consumerGroup, String eventKey);

    boolean isConsumed(long tenantId, String consumerGroup, String eventKey);
}
