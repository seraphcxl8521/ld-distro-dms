package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributorStatusFacadeImplTest {

    private static final long TENANT_ID = 42L;

    private DistributorMapper distributorMapper;
    private DistributorStatusFacadeImpl facade;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DistributorEntity.class);
    }

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        distributorMapper = mock(DistributorMapper.class);
        facade = new DistributorStatusFacadeImpl(distributorMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void isActiveTrueOnlyForActiveStatusAndBindsTenantContext() {
        when(distributorMapper.selectOne(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            DistributorEntity entity = new DistributorEntity();
            entity.setId(7L);
            entity.setStatus(DistributorStatus.ACTIVE);
            return entity;
        });

        assertThat(facade.isActive(TENANT_ID, 7L)).isTrue();
        assertThat(TenantContext.getTenantId()).isNull();

        doReturn(entityWithStatus(DistributorStatus.FROZEN)).when(distributorMapper).selectOne(any());
        assertThat(facade.isActive(TENANT_ID, 7L)).isFalse();
        doReturn(entityWithStatus(DistributorStatus.TERMINATED)).when(distributorMapper).selectOne(any());
        assertThat(facade.isActive(TENANT_ID, 7L)).isFalse();
    }

    @Test
    void findStatusReturnsEmptyWhenMissingOrSoftDeleted() {
        when(distributorMapper.selectOne(any())).thenReturn(null);

        assertThat(facade.findStatus(TENANT_ID, 404L)).isEmpty();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper).selectOne(captor.capture());
        LambdaQueryWrapper<DistributorEntity> wrapper = (LambdaQueryWrapper<DistributorEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("id").contains("deleted_at IS NULL");
        assertThat(wrapper.getParamNameValuePairs()).containsValues(TENANT_ID, 404L);
    }

    @Test
    void findStatusReturnsActualStatus() {
        when(distributorMapper.selectOne(any())).thenReturn(entityWithStatus(DistributorStatus.FROZEN));

        assertThat(facade.findStatus(TENANT_ID, 7L)).contains(DistributorStatus.FROZEN);
    }

    private static DistributorEntity entityWithStatus(DistributorStatus status) {
        DistributorEntity entity = new DistributorEntity();
        entity.setId(7L);
        entity.setStatus(status);
        return entity;
    }
}
