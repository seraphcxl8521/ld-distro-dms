package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.AttributionSnapshotFacade.AttributionNode;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AttributionSnapshotFacadeImplTest {

    private static final long TENANT_ID = 41L;

    private DistributorMapper distributorMapper;
    private AttributionSnapshotFacadeImpl facade;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DistributorEntity.class);
    }

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        distributorMapper = mock(DistributorMapper.class);
        facade = new AttributionSnapshotFacadeImpl(distributorMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void throwsNotFoundWhenDirectDistributorMissing() {
        when(distributorMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> facade.snapshotChain(TENANT_ID, 101L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("分销商不存在")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(distributorMapper, never()).selectList(any());
    }

    @ParameterizedTest
    @EnumSource(value = DistributorStatus.class, names = {"FROZEN", "PENDING", "REJECTED", "TERMINATED"})
    void rejectsNonActiveDirectDistributor(DistributorStatus status) {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(101L, 1L, 2, status, "/0/10/"));

        assertThatThrownBy(() -> facade.snapshotChain(TENANT_ID, 101L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("直推分销商当前状态不可参与归因")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        verify(distributorMapper, never()).selectList(any());
    }

    @Test
    void returnsFullChainFromNearToFarWithFrozenAndTierlessAncestors() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(301L, 3L, 2, DistributorStatus.ACTIVE, "/0/100/200/"));
        when(distributorMapper.selectList(any())).thenReturn(List.of(
                distributor(100L, null, 5, DistributorStatus.ACTIVE, "/0/"),
                distributor(200L, 4L, 3, DistributorStatus.FROZEN, "/0/100/")));

        List<AttributionNode> chain = facade.snapshotChain(TENANT_ID, 301L);

        assertThat(chain).containsExactly(
                new AttributionNode(301L, 0, 3L, 2, DistributorStatus.ACTIVE),
                new AttributionNode(200L, 1, 4L, 3, DistributorStatus.FROZEN),
                new AttributionNode(100L, 2, null, 5, DistributorStatus.ACTIVE));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper).selectList(captor.capture());
        LambdaQueryWrapper<DistributorEntity> wrapper = (LambdaQueryWrapper<DistributorEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("id IN").contains("deleted_at IS NULL");
        assertThat(wrapper.getParamNameValuePairs()).containsValues(TENANT_ID, 100L, 200L);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void directIsRootReturnsOnlyDirectNode() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(1L, null, 0, DistributorStatus.ACTIVE, "/0/"));

        List<AttributionNode> chain = facade.snapshotChain(TENANT_ID, 1L);

        assertThat(chain).containsExactly(new AttributionNode(1L, 0, null, 0, DistributorStatus.ACTIVE));
        verify(distributorMapper, never()).selectList(any());
    }

    @Test
    void keepsOrderAndContinuesWhenSomeAncestorIsMissing() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(301L, 3L, 2, DistributorStatus.ACTIVE, "/0/100/200/"));
        when(distributorMapper.selectList(any())).thenReturn(List.of(
                distributor(100L, 1L, 1, DistributorStatus.TERMINATED, "/0/")));

        List<AttributionNode> chain = facade.snapshotChain(TENANT_ID, 301L);

        assertThat(chain).extracting(AttributionNode::distributorId, AttributionNode::level)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(301L, 0),
                        org.assertj.core.groups.Tuple.tuple(100L, 1));
        assertThat(chain.get(1).status()).isEqualTo(DistributorStatus.TERMINATED);
    }

    @Test
    void bindsTenantContextDuringQuery() {
        when(distributorMapper.selectOne(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return distributor(1L, null, 0, DistributorStatus.ACTIVE, "/0/");
        });

        facade.snapshotChain(TENANT_ID, 1L);

        assertThat(TenantContext.getTenantId()).isNull();
    }

    private static DistributorEntity distributor(long id, Long tierId, int tierLevel,
                                                 DistributorStatus status, String ancestorPath) {
        DistributorEntity entity = new DistributorEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setTierId(tierId);
        entity.setTierLevel(tierLevel);
        entity.setStatus(status);
        entity.setAncestorPath(ancestorPath);
        return entity;
    }
}
