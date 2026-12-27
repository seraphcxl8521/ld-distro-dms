package com.ld.dms.distributor.infrastructure.idempotency;

import com.ld.dms.common.outbox.EventConsumeLogEntity;
import com.ld.dms.distributor.infrastructure.mapper.EventConsumeLogMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MyBatisEventConsumeIdempotencyAdapterTest {

    @Test
    void firstConsumeReturnsTrueAndDuplicateKeyReturnsFalse() {
        EventConsumeLogMapper mapper = mock(EventConsumeLogMapper.class);
        when(mapper.insert(any(EventConsumeLogEntity.class))).thenReturn(1);
        MyBatisEventConsumeIdempotencyAdapter adapter = new MyBatisEventConsumeIdempotencyAdapter(mapper);

        assertThat(adapter.tryAcquire(7L, "DST_UPGRADE", "ORDER:1")).isTrue();

        ArgumentCaptor<EventConsumeLogEntity> captor = ArgumentCaptor.forClass(EventConsumeLogEntity.class);
        org.mockito.Mockito.verify(mapper).insert(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(7L);
        assertThat(captor.getValue().getConsumerGroup()).isEqualTo("DST_UPGRADE");
        assertThat(captor.getValue().getEventKey()).isEqualTo("ORDER:1");
        assertThat(captor.getValue().getConsumedAt()).isNotNull();

        when(mapper.insert(any(EventConsumeLogEntity.class))).thenThrow(new DuplicateKeyException("dup"));
        assertThat(adapter.tryAcquire(7L, "DST_UPGRADE", "ORDER:1")).isFalse();
    }
}
