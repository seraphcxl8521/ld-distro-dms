package com.ld.dms.distributor.application.portal;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributorPortalServiceTest {

    private static final long TENANT_ID = 9L;
    private static final long DISTRIBUTOR_ID = 100L;

    private DistributorMapper distributorMapper;
    private TierMapper tierMapper;
    private DistributorPortalService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        distributorMapper = mock(DistributorMapper.class);
        tierMapper = mock(TierMapper.class);
        service = new DistributorPortalService(distributorMapper, tierMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void getProfileReturnsMaskedFieldsAndMetricsForActiveDistributor() {
        DistributorEntity entity = distributor(DISTRIBUTOR_ID, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(entity);

        DistributorProfileView view = service.getProfile(DISTRIBUTOR_ID);

        assertThat(view).isEqualTo(new DistributorProfileView(
                DISTRIBUTOR_ID, "DST0000000100", "INVCODE1", "138****1234", "小店",
                DistributorStatus.ACTIVE, 3L, 2, 123456L, 17, 4));
    }

    @Test
    void getProfileRejectsNonActiveOrMissingDistributor() {
        assertThatThrownBy(() -> service.getProfile(DISTRIBUTOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        DistributorStatus[] nonActive = {DistributorStatus.FROZEN, DistributorStatus.TERMINATED,
                DistributorStatus.PENDING, DistributorStatus.REJECTED};
        for (DistributorStatus status : nonActive) {
            when(distributorMapper.selectOne(any())).thenReturn(distributor(DISTRIBUTOR_ID, status));
            assertThatThrownBy(() -> service.getProfile(DISTRIBUTOR_ID))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        }
    }

    @Test
    void listDirectSubordinatesQueriesNonTerminatedChildrenWithMaskedMobileAndPaging() {
        DistributorEntity self = distributor(DISTRIBUTOR_ID, DistributorStatus.ACTIVE);
        DistributorEntity child = new DistributorEntity();
        child.setId(201L);
        child.setTenantId(TENANT_ID);
        child.setDistributorNo("DST0000000201");
        child.setNickname("直推A");
        child.setMobileMasked("139****5678");
        child.setStatus(DistributorStatus.ACTIVE);
        child.setTierId(4L);
        child.setTierLevel(3);
        child.setCreatedAt(LocalDateTime.of(2026, 5, 6, 7, 8));
        when(distributorMapper.selectOne(any())).thenReturn(self);
        when(distributorMapper.selectCount(any())).thenReturn(25L);
        when(distributorMapper.selectList(any())).thenReturn(List.of(child));

        PageResult<DirectSubordinateView> page = service.listDirectSubordinates(DISTRIBUTOR_ID, new PageQuery(2, 10));

        assertThat(page.total()).isEqualTo(25L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        assertThat(page.items()).containsExactly(new DirectSubordinateView(
                201L, "DST0000000201", "直推A", "139****5678", DistributorStatus.ACTIVE,
                4L, 3, LocalDateTime.of(2026, 5, 6, 7, 8)));

        ArgumentCaptor<QueryWrapper<DistributorEntity>> countCaptor = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(distributorMapper).selectCount(countCaptor.capture());
        String countSql = countCaptor.getValue().getSqlSegment();
        assertThat(countSql).contains("parent_id").contains("deleted_at IS NULL").contains("status <>");
        assertThat(countCaptor.getValue().getParamNameValuePairs().values())
                .contains(DISTRIBUTOR_ID, DistributorStatus.TERMINATED);

        ArgumentCaptor<QueryWrapper<DistributorEntity>> listCaptor = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(distributorMapper).selectList(listCaptor.capture());
        String listSql = listCaptor.getValue().getSqlSegment();
        assertThat(listSql).contains("ORDER BY created_at DESC,id DESC").contains("LIMIT 10, 10");
    }

    @Test
    void listDirectSubordinatesReturnsEmptyPageWhenNoChildren() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(DISTRIBUTOR_ID, DistributorStatus.ACTIVE));
        when(distributorMapper.selectCount(any())).thenReturn(0L);

        PageResult<DirectSubordinateView> page = service.listDirectSubordinates(DISTRIBUTOR_ID, new PageQuery(1, 20));

        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isZero();
        verify(distributorMapper, never()).selectList(any());
    }

    @Test
    void listDirectSubordinatesRejectsInvalidPageQuery() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(DISTRIBUTOR_ID, DistributorStatus.ACTIVE));

        assertThatThrownBy(() -> service.listDirectSubordinates(DISTRIBUTOR_ID, new PageQuery(0, 10)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(distributorMapper, never()).selectCount(any());
    }

    @Test
    void listDirectSubordinatesRejectsFrozenDistributor() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(DISTRIBUTOR_ID, DistributorStatus.FROZEN));

        assertThatThrownBy(() -> service.listDirectSubordinates(DISTRIBUTOR_ID, new PageQuery(1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
    }

    @Test
    void getUpgradeProgressReturnsNextTierThresholdsAndGaps() {
        DistributorEntity entity = distributor(DISTRIBUTOR_ID, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(entity);
        when(tierMapper.selectOne(any())).thenReturn(currentTier(3L, "银牌", 2),
                nextTier(4L, "金牌", 3,
                        "{\"matchMode\":\"ALL\",\"minSettledSalesAmount\":200000,\"minSettledOrderCount\":20,"
                                + "\"minDirectActiveCount\":6}"));

        DistributorUpgradeProgressView view = service.getUpgradeProgress(DISTRIBUTOR_ID);

        assertThat(view.currentTierId()).isEqualTo(3L);
        assertThat(view.currentTierLevel()).isEqualTo(2);
        assertThat(view.currentTierName()).isEqualTo("银牌");
        assertThat(view.settledSalesAmount()).isEqualTo(123456L);
        assertThat(view.settledOrderCount()).isEqualTo(17);
        assertThat(view.directActiveCount()).isEqualTo(4);
        assertThat(view.nextTierId()).isEqualTo(4L);
        assertThat(view.nextTierName()).isEqualTo("金牌");
        assertThat(view.nextTierLevel()).isEqualTo(3);
        assertThat(view.requiredSettledSalesAmount()).isEqualTo(200000L);
        assertThat(view.requiredSettledOrderCount()).isEqualTo(20);
        assertThat(view.requiredDirectActiveCount()).isEqualTo(6);
        assertThat(view.salesAmountGap()).isEqualTo(200000L - 123456L);
        assertThat(view.orderCountGap()).isEqualTo(3);
        assertThat(view.directActiveCountGap()).isEqualTo(2);

        ArgumentCaptor<QueryWrapper<TierEntity>> captor = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(tierMapper, org.mockito.Mockito.times(2)).selectOne(captor.capture());
        String nextQuerySql = captor.getAllValues().get(1).getSqlSegment();
        assertThat(nextQuerySql).contains("tier_level >").contains("ORDER BY tier_level ASC,id ASC")
                .contains("LIMIT 1");
        assertThat(captor.getAllValues().get(1).getParamNameValuePairs().values()).contains(2);
    }

    @Test
    void getUpgradeProgressClampsGapAtZeroAndIgnoresNonPositiveThresholds() {
        DistributorEntity entity = distributor(DISTRIBUTOR_ID, DistributorStatus.ACTIVE);
        entity.setDirectActiveCount(10);
        when(distributorMapper.selectOne(any())).thenReturn(entity);
        when(tierMapper.selectOne(any())).thenReturn(currentTier(3L, "银牌", 2),
                nextTier(4L, "金牌", 3,
                        "{\"matchMode\":\"ANY\",\"minSettledSalesAmount\":100000,\"minSettledOrderCount\":0,"
                                + "\"minDirectActiveCount\":-1}"));

        DistributorUpgradeProgressView view = service.getUpgradeProgress(DISTRIBUTOR_ID);

        assertThat(view.salesAmountGap()).isZero();
        assertThat(view.requiredSettledOrderCount()).isNull();
        assertThat(view.orderCountGap()).isNull();
        assertThat(view.requiredDirectActiveCount()).isNull();
        assertThat(view.directActiveCountGap()).isNull();
    }

    @Test
    void getUpgradeProgressReturnsNoNextTierWhenAtHighestLevel() {
        DistributorEntity entity = distributor(DISTRIBUTOR_ID, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(entity);
        when(tierMapper.selectOne(any())).thenReturn(currentTier(5L, "钻石", 5), (TierEntity) null);

        DistributorUpgradeProgressView view = service.getUpgradeProgress(DISTRIBUTOR_ID);

        assertThat(view.currentTierName()).isEqualTo("钻石");
        assertThat(view.nextTierId()).isNull();
        assertThat(view.nextTierName()).isNull();
        assertThat(view.nextTierLevel()).isNull();
        assertThat(view.requiredSettledSalesAmount()).isNull();
        assertThat(view.salesAmountGap()).isNull();
        assertThat(view.orderCountGap()).isNull();
        assertThat(view.directActiveCountGap()).isNull();
    }

    private static DistributorEntity distributor(long id, DistributorStatus status) {
        DistributorEntity entity = new DistributorEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setDistributorNo("DST0000000100");
        entity.setInviteCode("INVCODE1");
        entity.setMobileMasked("138****1234");
        entity.setNickname("小店");
        entity.setStatus(status);
        entity.setTierId(3L);
        entity.setTierLevel(2);
        entity.setSettledSalesAmount(123456L);
        entity.setSettledOrderCount(17);
        entity.setDirectActiveCount(4);
        return entity;
    }

    private static TierEntity currentTier(long id, String name, int level) {
        TierEntity tier = new TierEntity();
        tier.setId(id);
        tier.setTenantId(TENANT_ID);
        tier.setTierName(name);
        tier.setTierLevel(level);
        return tier;
    }

    private static TierEntity nextTier(long id, String name, int level, String ruleJson) {
        TierEntity tier = currentTier(id, name, level);
        tier.setUpgradeRuleJson(ruleJson);
        return tier;
    }
}
