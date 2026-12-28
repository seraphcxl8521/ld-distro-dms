package com.ld.dms.distributor.infrastructure.idempotency;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.outbox.EventConsumeLogEntity;
import com.ld.dms.distributor.infrastructure.mapper.EventConsumeLogMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MyBatisEventConsumeIdempotencyAdapterTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, EventConsumeLogEntity.class);
    }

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

    @Test
    void isConsumedQueriesByTenantGroupAndEventKey() {
        EventConsumeLogMapper mapper = mock(EventConsumeLogMapper.class);
        when(mapper.selectCount(any())).thenReturn(1L, 0L);
        MyBatisEventConsumeIdempotencyAdapter adapter = new MyBatisEventConsumeIdempotencyAdapter(mapper);

        assertThat(adapter.isConsumed(7L, "CMS_ORDER_CREATED", "ORDER_CREATED:1")).isTrue();
        assertThat(adapter.isConsumed(7L, "CMS_ORDER_CREATED", "ORDER_CREATED:1")).isFalse();

        ArgumentCaptor<LambdaQueryWrapper> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper, org.mockito.Mockito.times(2)).selectCount(captor.capture());
        LambdaQueryWrapper<EventConsumeLogEntity> wrapper = captor.getValue();
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("consumer_group").contains("event_key");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(7L, "CMS_ORDER_CREATED", "ORDER_CREATED:1");
    }
}
