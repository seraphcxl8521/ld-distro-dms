package com.ld.dms.distributor.infrastructure.idempotency;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.outbox.EventConsumeLogEntity;
import com.ld.dms.distributor.infrastructure.mapper.EventConsumeLogMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/**
 * 基于 cmn_event_consume_log 唯一键的通用事件消费幂等适配器。
 */
@Repository
public class MyBatisEventConsumeIdempotencyAdapter implements EventConsumeIdempotencyPort {

    private final EventConsumeLogMapper mapper;

    public MyBatisEventConsumeIdempotencyAdapter(EventConsumeLogMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public boolean isConsumed(long tenantId, String consumerGroup, String eventKey) {
        Long count = mapper.selectCount(new LambdaQueryWrapper<EventConsumeLogEntity>()
                .eq(EventConsumeLogEntity::getTenantId, tenantId)
                .eq(EventConsumeLogEntity::getConsumerGroup, consumerGroup)
                .eq(EventConsumeLogEntity::getEventKey, eventKey));
        return count != null && count > 0;
    }

    @Override
    public boolean tryAcquire(long tenantId, String consumerGroup, String eventKey) {
        EventConsumeLogEntity entity = new EventConsumeLogEntity();
        entity.setTenantId(tenantId);
        entity.setConsumerGroup(consumerGroup);
        entity.setEventKey(eventKey);
        entity.setConsumedAt(LocalDateTime.now());
        try {
            mapper.insert(entity);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }
}
