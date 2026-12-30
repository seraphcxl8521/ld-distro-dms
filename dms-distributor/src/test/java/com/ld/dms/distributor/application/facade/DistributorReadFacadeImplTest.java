package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.distributor.application.tree.DistributorTreeService;
import com.ld.dms.distributor.application.tree.SubtreeNodeView;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.ReparentLogEntity;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import com.ld.dms.distributor.domain.TierChangeType;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.ReparentLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierChangeLogMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.RecordComponent;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DistributorReadFacadeImplTest {

    private static final long TENANT_ID = 42L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 30, 10, 0, 0);

    private DistributorMapper distributorMapper;
    private TierChangeLogMapper tierChangeLogMapper;
    private ReparentLogMapper reparentLogMapper;
    private DistributorTreeService distributorTreeService;
    private DistributorReadFacadeImpl facade;

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        distributorMapper = mock(DistributorMapper.class);
        tierChangeLogMapper = mock(TierChangeLogMapper.class);
        reparentLogMapper = mock(ReparentLogMapper.class);
        distributorTreeService = mock(DistributorTreeService.class);
        facade = new DistributorReadFacadeImpl(distributorMapper, tierChangeLogMapper,
                reparentLogMapper, distributorTreeService);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void searchDistributorsRejectsPageSizeAboveFiftyAndInvalidTenant() {
        DistributorReadFacade.DistributorSearchQuery query =
                new DistributorReadFacade.DistributorSearchQuery(null, null, null, 1, 51);

        assertThatThrownBy(() -> facade.searchDistributors(TENANT_ID, query))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.searchDistributors(TENANT_ID,
                new DistributorReadFacade.DistributorSearchQuery(null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.searchDistributors(0L, query))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(distributorMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchDistributorsBindsTenantAppliesFiltersAndMasksMobile() {
        when(distributorMapper.selectCount(any())).thenReturn(1L);
        when(distributorMapper.selectPage(any(Page.class), any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            Page<DistributorEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(distributor(7L, DistributorStatus.ACTIVE)));
            return pageArg;
        });

        PageResult<DistributorReadFacade.DistributorSummary> page = facade.searchDistributors(TENANT_ID,
                new DistributorReadFacade.DistributorSearchQuery(DistributorStatus.ACTIVE, 3L, "nick", 2, 10));

        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        DistributorReadFacade.DistributorSummary summary = page.items().get(0);
        assertThat(summary.id()).isEqualTo(7L);
        assertThat(summary.mobileMasked()).isEqualTo("138****1234");
        assertThat(Arrays.stream(DistributorReadFacade.DistributorSummary.class.getRecordComponents())
                .map(RecordComponent::getName))
                .noneMatch(name -> name.toLowerCase().contains("encrypted") || name.toLowerCase().contains("plain"));

        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper).selectCount(captor.capture());
        QueryWrapper<DistributorEntity> wrapper = (QueryWrapper<DistributorEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id")
                .contains("deleted_at IS NULL")
                .contains("status")
                .contains("tier_id")
                .contains("nickname")
                .contains("distributor_no");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, DistributorStatus.ACTIVE, 3L, "%nick%");

        ArgumentCaptor<Page<DistributorEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> pageWrapperCaptor =
                ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper).selectPage(pageCaptor.capture(), pageWrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(10);
        assertThat(pageCaptor.getValue().searchCount()).isFalse();
        QueryWrapper<DistributorEntity> pageWrapper =
                (QueryWrapper<DistributorEntity>) (Object) pageWrapperCaptor.getValue();
        assertThat(pageWrapper.getSqlSegment())
                .contains("tenant_id")
                .doesNotContain("LIMIT");
    }

    @Test
    void getDistributorDetailReturnsMaskedDetailAndRejectsMissing() {
        when(distributorMapper.selectOne(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return distributor(7L, DistributorStatus.FROZEN);
        });

        DistributorReadFacade.DistributorDetail detail = facade.getDistributorDetail(TENANT_ID, 7L);

        assertThat(detail.id()).isEqualTo(7L);
        assertThat(detail.mobileMasked()).isEqualTo("138****1234");
        assertThat(detail.status()).isEqualTo(DistributorStatus.FROZEN);
        assertThat(TenantContext.getTenantId()).isNull();

        doReturn(null).when(distributorMapper).selectOne(any());
        assertThatThrownBy(() -> facade.getDistributorDetail(TENANT_ID, 404L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void listTierChangeLogsAndReparentLogsBindTenant() {
        TierChangeLogEntity tierLog = new TierChangeLogEntity();
        tierLog.setId(1L);
        tierLog.setDistributorId(7L);
        tierLog.setOldTierId(2L);
        tierLog.setNewTierId(3L);
        tierLog.setChangeType(TierChangeType.MANUAL_ADJUST);
        tierLog.setReason("manual");
        tierLog.setCreatedAt(NOW);
        when(tierChangeLogMapper.selectList(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return List.of(tierLog);
        });

        ReparentLogEntity reparentLog = new ReparentLogEntity();
        reparentLog.setId(2L);
        reparentLog.setDistributorId(7L);
        reparentLog.setOldParentId(10L);
        reparentLog.setNewParentId(20L);
        reparentLog.setAffectedSubtreeCount(3);
        reparentLog.setCreatedAt(NOW);
        when(reparentLogMapper.selectList(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return List.of(reparentLog);
        });

        List<DistributorReadFacade.TierChangeLog> tierLogs = facade.listTierChangeLogs(TENANT_ID, 7L);
        List<DistributorReadFacade.ReparentLog> reparentLogs = facade.listReparentLogs(TENANT_ID, 7L);

        assertThat(tierLogs).singleElement().satisfies(log -> {
            assertThat(log.changeType()).isEqualTo(TierChangeType.MANUAL_ADJUST);
            assertThat(log.newTierId()).isEqualTo(3L);
        });
        assertThat(reparentLogs).singleElement().satisfies(log -> {
            assertThat(log.oldParentId()).isEqualTo(10L);
            assertThat(log.newParentId()).isEqualTo(20L);
        });
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void getDistributorTreeBuildsAncestorChainAndSubtree() {
        DistributorEntity root = distributor(30L, DistributorStatus.ACTIVE);
        root.setAncestorPath("/0/10/20/");
        DistributorEntity parent = distributor(20L, DistributorStatus.ACTIVE);
        DistributorEntity grandParent = distributor(10L, DistributorStatus.FROZEN);
        when(distributorMapper.selectOne(any())).thenReturn(root);
        when(distributorMapper.selectList(any())).thenReturn(List.of(parent, grandParent));
        when(distributorTreeService.listSubtree(anyLong(), anyInt())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return List.of(new SubtreeNodeView(31L, "D31", "child", "139****5678", 30L, 1,
                    3L, 2, DistributorStatus.ACTIVE, 1));
        });

        DistributorReadFacade.DistributorTree tree = facade.getDistributorTree(TENANT_ID, 30L, 2);

        assertThat(tree.attributionChain()).extracting(DistributorReadFacade.AttributionNode::distributorId)
                .containsExactly(30L, 20L, 10L);
        assertThat(tree.attributionChain()).extracting(DistributorReadFacade.AttributionNode::level)
                .containsExactly(0, 1, 2);
        assertThat(tree.attributionChain().get(0).mobileMasked()).isEqualTo("138****1234");
        assertThat(tree.subtree()).singleElement().satisfies(node -> {
            assertThat(node.id()).isEqualTo(31L);
            assertThat(node.mobileMasked()).isEqualTo("139****5678");
        });
        verify(distributorTreeService).listSubtree(30L, 2);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void getDistributorTreeRejectsNegativeDepth() {
        assertThatThrownBy(() -> facade.getDistributorTree(TENANT_ID, 30L, -1))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(distributorMapper, distributorTreeService);
    }

    @Test
    void countPendingDistributorsFiltersTenantAndPendingStatus() {
        when(distributorMapper.selectCount(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return 3L;
        });

        assertThat(facade.countPendingDistributors(TENANT_ID)).isEqualTo(3L);

        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper).selectCount(captor.capture());
        QueryWrapper<DistributorEntity> wrapper = (QueryWrapper<DistributorEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("status").contains("deleted_at IS NULL");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, DistributorStatus.PENDING);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    private static DistributorEntity distributor(long id, DistributorStatus status) {
        DistributorEntity entity = new DistributorEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setDistributorNo("D" + id);
        entity.setNickname("nick" + id);
        entity.setMobileEncrypted("cipher-secret");
        entity.setMobileMasked("138****1234");
        entity.setParentId(10L);
        entity.setDepth(2);
        entity.setTierId(3L);
        entity.setTierLevel(2);
        entity.setStatus(status);
        entity.setDirectActiveCount(1);
        entity.setCreatedAt(NOW);
        return entity;
    }
}
