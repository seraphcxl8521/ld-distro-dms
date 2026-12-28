package com.ld.dms.commission.application.query;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionReversalEntity;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CommissionQueryServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long RECORD_ID = 501L;
    private static final long ORDER_ID = 1001L;
    private static final long ORDER_ITEM_ID = 2001L;
    private static final long REVERSE_ORDER_ID = 3001L;
    private static final long MY_DISTRIBUTOR_ID = 55L;
    private static final long OTHER_DISTRIBUTOR_ID = 66L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);
    private static final LocalDateTime REVERSED_AT = LocalDateTime.of(2026, 12, 20, 8, 0, 0);

    private CommissionRecordMapper commissionRecordMapper;
    private CommissionReversalMapper commissionReversalMapper;
    private CommissionQueryService service;

    @BeforeEach
    void setUp() {
        commissionRecordMapper = mock(CommissionRecordMapper.class);
        commissionReversalMapper = mock(CommissionReversalMapper.class);
        service = new CommissionQueryService(commissionRecordMapper, commissionReversalMapper);
        TenantContext.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void pageRecordsRejectsInvalidPaginationSortAndTimeRange() {
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, null, null, 0, 20, null, null)));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, null, null, 1, 101, null, null)));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, null, null, 1, 20, "created_at", null)));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, null, null, 1, 20, "id; DROP TABLE", null)));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, null, null, 1, 20, "createdAt", "up")));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, TO, FROM, 1, 20, null, null)));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, NOW, NOW, 1, 20, null, null)));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, "paidAt", FROM, TO, 1, 20, null, null)));
        assertBadRequest(() -> service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, "reversed_at", FROM, TO, 1, 20, null, null)));
        verifyNoInteractions(commissionRecordMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageRecordsAppliesTenantFiltersHalfOpenRangeAndDefaultSort() {
        CommissionRecordEntity entity = record();
        when(commissionRecordMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CommissionRecordEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(entity));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<CommissionRecordView> page = service.pageRecords(new CommissionRecordQuery(
                ORDER_ID, OTHER_DISTRIBUTOR_ID, CommissionStatus.SETTLED, CommissionType.DIRECT,
                null, FROM, TO, 2, 10, null, null));

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        assertThat(page.items()).hasSize(1);
        CommissionRecordView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(RECORD_ID);
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.orderItemId()).isEqualTo(ORDER_ITEM_ID);
        assertThat(view.beneficiaryDistributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.commissionType()).isEqualTo(CommissionType.DIRECT);
        assertThat(view.depthLevel()).isEqualTo(1);
        assertThat(view.commissionableAmount()).isEqualTo(10000L);
        assertThat(view.rateBps()).isEqualTo(500);
        assertThat(view.commissionAmount()).isEqualTo(500L);
        assertThat(view.reversedAmount()).isEqualTo(100L);
        assertThat(view.status()).isEqualTo(CommissionStatus.SETTLED);
        assertThat(view.settledAt()).isEqualTo(NOW);
        assertThat(view.reversedAt()).isEqualTo(REVERSED_AT);
        assertThat(view.createdAt()).isEqualTo(FROM);
        assertThat(view.updatedAt()).isEqualTo(NOW);

        ArgumentCaptor<Page<CommissionRecordEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<CommissionRecordEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(10);
        QueryWrapper<CommissionRecordEntity> wrapper =
                (QueryWrapper<CommissionRecordEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("beneficiary_distributor_id")
                .contains("order_id").contains("status").contains("commission_type")
                .contains("created_at >=").contains("created_at <")
                .contains("ORDER BY created_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, ORDER_ID, OTHER_DISTRIBUTOR_ID, CommissionStatus.SETTLED,
                        CommissionType.DIRECT, FROM, TO);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageRecordsWhitelistsCommissionAmountSortAscending() {
        when(commissionRecordMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CommissionRecordEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        PageResult<CommissionRecordView> page = service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, null, null, null, null, null, "commissionAmount", "asc"));

        assertThat(page.items()).isEmpty();
        assertThat(page.pageNo()).isEqualTo(1);
        assertThat(page.pageSize()).isEqualTo(20);
        ArgumentCaptor<Wrapper<CommissionRecordEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment())
                .contains("ORDER BY commission_amount ASC,id ASC")
                .doesNotContain("commissionAmount");
    }

    @Test
    void getRecordDetailThrowsNotFoundWithoutQueryingReversals() {
        when(commissionRecordMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.getRecordDetail(RECORD_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verifyNoInteractions(commissionReversalMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getRecordDetailBindsTenantAndLoadsReversals() {
        when(commissionRecordMapper.selectOne(any(Wrapper.class))).thenReturn(record());
        CommissionReversalEntity first = reversal(801L, 100L);
        CommissionReversalEntity second = reversal(802L, 50L);
        when(commissionReversalMapper.selectList(any(Wrapper.class))).thenReturn(List.of(first, second));

        CommissionRecordDetailView detail = service.getRecordDetail(RECORD_ID);

        assertThat(detail.record().id()).isEqualTo(RECORD_ID);
        assertThat(detail.reversals()).hasSize(2);
        assertThat(detail.reversals().get(0).id()).isEqualTo(801L);
        assertThat(detail.reversals().get(0).commissionRecordId()).isEqualTo(RECORD_ID);
        assertThat(detail.reversals().get(0).reversalAmount()).isEqualTo(100L);
        assertThat(detail.reversals().get(0).sourceStatus()).isEqualTo(ReversalSourceStatus.FROZEN);
        assertThat(detail.reversals().get(1).id()).isEqualTo(802L);

        ArgumentCaptor<QueryWrapper<CommissionRecordEntity>> recordCaptor =
                ArgumentCaptor.forClass(QueryWrapper.class);
        verify(commissionRecordMapper).selectOne(recordCaptor.capture());
        assertThat(recordCaptor.getValue().getSqlSegment()).contains("tenant_id").contains("id");
        assertThat(recordCaptor.getValue().getParamNameValuePairs().values()).contains(TENANT_ID, RECORD_ID);

        ArgumentCaptor<QueryWrapper<CommissionReversalEntity>> reversalCaptor =
                ArgumentCaptor.forClass(QueryWrapper.class);
        verify(commissionReversalMapper).selectList(reversalCaptor.capture());
        assertThat(reversalCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("commission_record_id")
                .contains("ORDER BY created_at DESC,id DESC");
        assertThat(reversalCaptor.getValue().getParamNameValuePairs().values()).contains(TENANT_ID, RECORD_ID);
    }

    @Test
    void pageReversalsRejectsInvalidPaginationSortAndTimeRange() {
        assertBadRequest(() -> service.pageReversals(new CommissionReversalQuery(
                null, null, null, null, null, null, null, 1, 101, null, null)));
        assertBadRequest(() -> service.pageReversals(new CommissionReversalQuery(
                null, null, null, null, null, null, null, 0, 20, null, null)));
        assertBadRequest(() -> service.pageReversals(new CommissionReversalQuery(
                null, null, null, null, null, null, null, 1, 20, "commissionAmount", null)));
        assertBadRequest(() -> service.pageReversals(new CommissionReversalQuery(
                null, null, null, null, null, FROM, TO, 1, 20, "reversalAmount", "sideways")));
        assertBadRequest(() -> service.pageReversals(new CommissionReversalQuery(
                null, null, null, null, null, TO, FROM, 1, 20, null, null)));
        assertBadRequest(() -> service.pageReversals(new CommissionReversalQuery(
                null, null, null, null, "settledAt", FROM, TO, 1, 20, null, null)));
        verifyNoInteractions(commissionReversalMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageReversalsAppliesFiltersHalfOpenRangeAndReversalSort() {
        when(commissionReversalMapper.selectPage(any(Page.class), any(Wrapper.class)))
                .thenAnswer(invocation -> {
                    Page<CommissionReversalEntity> pageArg = invocation.getArgument(0);
                    pageArg.setRecords(List.of(reversal(801L, 100L)));
                    pageArg.setTotal(1L);
                    return pageArg;
                });

        PageResult<CommissionReversalView> page = service.pageReversals(new CommissionReversalQuery(
                ORDER_ID, REVERSE_ORDER_ID, MY_DISTRIBUTOR_ID, ReversalSourceStatus.SETTLED,
                "createdAt", FROM, TO, 1, 20, "reversalAmount", "asc"));

        assertThat(page.total()).isEqualTo(1L);
        CommissionReversalView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(801L);
        assertThat(view.reverseOrderId()).isEqualTo(REVERSE_ORDER_ID);
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.orderItemId()).isEqualTo(ORDER_ITEM_ID);
        assertThat(view.commissionRecordId()).isEqualTo(RECORD_ID);
        assertThat(view.beneficiaryDistributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.reversalAmount()).isEqualTo(100L);
        assertThat(view.sourceStatus()).isEqualTo(ReversalSourceStatus.FROZEN);
        assertThat(view.createdAt()).isEqualTo(FROM);

        ArgumentCaptor<Wrapper<CommissionReversalEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionReversalMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<CommissionReversalEntity> wrapper =
                (QueryWrapper<CommissionReversalEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("beneficiary_distributor_id")
                .contains("order_id").contains("reverse_order_id").contains("source_status")
                .contains("created_at >=").contains("created_at <")
                .contains("ORDER BY reversal_amount ASC,id ASC");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, ORDER_ID, REVERSE_ORDER_ID, MY_DISTRIBUTOR_ID,
                        ReversalSourceStatus.SETTLED, FROM, TO);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageDistributorRecordsOverridesBeneficiaryAndKeepsOtherFilters() {
        when(commissionRecordMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CommissionRecordEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(record()));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<CommissionRecordView> page = service.pageDistributorRecords(MY_DISTRIBUTOR_ID,
                new CommissionRecordQuery(ORDER_ID, OTHER_DISTRIBUTOR_ID, CommissionStatus.PENDING,
                        CommissionType.INDIRECT, null, FROM, TO, 1, 20, "createdAt", "desc"));

        assertThat(page.items()).hasSize(1);
        ArgumentCaptor<Wrapper<CommissionRecordEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<CommissionRecordEntity> wrapper =
                (QueryWrapper<CommissionRecordEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("beneficiary_distributor_id")
                .contains("order_id").contains("status").contains("commission_type")
                .contains("ORDER BY created_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID, ORDER_ID, CommissionStatus.PENDING,
                        CommissionType.INDIRECT, FROM, TO)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);
        verify(commissionRecordMapper, never()).selectCount(any(Wrapper.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageDistributorReversalsOverridesBeneficiary() {
        when(commissionReversalMapper.selectPage(any(Page.class), any(Wrapper.class)))
                .thenAnswer(invocation -> {
                    Page<CommissionReversalEntity> pageArg = invocation.getArgument(0);
                    pageArg.setRecords(List.of(reversal(801L, 100L)));
                    pageArg.setTotal(1L);
                    return pageArg;
                });

        PageResult<CommissionReversalView> page = service.pageDistributorReversals(MY_DISTRIBUTOR_ID,
                new CommissionReversalQuery(ORDER_ID, REVERSE_ORDER_ID, OTHER_DISTRIBUTOR_ID,
                        ReversalSourceStatus.FROZEN, null, FROM, TO, 1, 20, null, null));

        assertThat(page.items()).hasSize(1);
        ArgumentCaptor<Wrapper<CommissionReversalEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionReversalMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<CommissionReversalEntity> wrapper =
                (QueryWrapper<CommissionReversalEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("beneficiary_distributor_id")
                .contains("order_id").contains("reverse_order_id").contains("source_status")
                .contains("ORDER BY created_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID, ORDER_ID, REVERSE_ORDER_ID,
                        ReversalSourceStatus.FROZEN, FROM, TO)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getDistributorSummaryMapsAggregatesAndBindsTenantAndDistributor() {
        when(commissionRecordMapper.selectMaps(any(Wrapper.class))).thenReturn(List.of(Map.of(
                "pending_amount", 350L,
                "settled_net_amount", 900L,
                "total_reversed_amount", 250L,
                "pending_count", 2L,
                "settled_count", 3L)));

        DistributorCommissionSummaryView summary = service.getDistributorSummary(MY_DISTRIBUTOR_ID);

        assertThat(summary).isEqualTo(new DistributorCommissionSummaryView(350L, 900L, 250L, 2L, 3L));
        ArgumentCaptor<Wrapper<CommissionRecordEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper).selectMaps(wrapperCaptor.capture());
        QueryWrapper<CommissionRecordEntity> wrapper =
                (QueryWrapper<CommissionRecordEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("beneficiary_distributor_id");
        assertThat(wrapper.getSqlSelect())
                .contains("PENDING").contains("SETTLED")
                .contains("commission_amount - reversed_amount")
                .contains("SUM(reversed_amount)")
                .contains("pending_count").contains("settled_count");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);
    }

    @Test
    void getDistributorSummaryReturnsZerosWhenAggregateRowIsEmpty() {
        when(commissionRecordMapper.selectMaps(any(Wrapper.class))).thenReturn(List.of());

        assertThat(service.getDistributorSummary(MY_DISTRIBUTOR_ID))
                .isEqualTo(new DistributorCommissionSummaryView(0L, 0L, 0L, 0L, 0L));
    }


    @Test
    @SuppressWarnings("unchecked")
    void pageRecordsSwitchesTimeFieldToSettledAtAndReversedAt() {
        when(commissionRecordMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CommissionRecordEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, "settledAt", FROM, TO, 1, 20, "settledAt", "desc"));
        service.pageRecords(new CommissionRecordQuery(
                null, null, null, null, "reversedAt", FROM, TO, 1, 20, "reversedAt", "asc"));

        ArgumentCaptor<Wrapper<CommissionRecordEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper, org.mockito.Mockito.times(2))
                .selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<CommissionRecordEntity> settledWrapper =
                (QueryWrapper<CommissionRecordEntity>) wrapperCaptor.getAllValues().get(0);
        assertThat(settledWrapper.getSqlSegment())
                .contains("settled_at >=").contains("settled_at <")
                .contains("ORDER BY settled_at DESC,id DESC")
                .doesNotContain("created_at");
        QueryWrapper<CommissionRecordEntity> reversedWrapper =
                (QueryWrapper<CommissionRecordEntity>) wrapperCaptor.getAllValues().get(1);
        assertThat(reversedWrapper.getSqlSegment())
                .contains("reversed_at >=").contains("reversed_at <")
                .contains("ORDER BY reversed_at ASC,id ASC")
                .doesNotContain("created_at");
    }

    @Test
    @SuppressWarnings("unchecked")
    void countAndBatchRecordsShareFiltersAndStableSort() {
        when(commissionRecordMapper.selectCount(any(Wrapper.class))).thenReturn(3L);
        when(commissionRecordMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CommissionRecordEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(record()));
            pageArg.setTotal(3L);
            return pageArg;
        });
        CommissionRecordQuery query = new CommissionRecordQuery(
                ORDER_ID, OTHER_DISTRIBUTOR_ID, CommissionStatus.SETTLED, CommissionType.DIRECT,
                "reversedAt", FROM, TO, 1, 20, "reversedAt", "asc");

        assertThat(service.countRecords(query)).isEqualTo(3L);
        assertThat(service.countDistributorRecords(MY_DISTRIBUTOR_ID, query)).isEqualTo(3L);
        List<CommissionRecordView> batch = service.listRecordBatch(query, 2, 500);
        List<CommissionRecordView> distributorBatch = service.listDistributorRecordBatch(MY_DISTRIBUTOR_ID, query, 2, 500);

        assertThat(batch).hasSize(1);
        assertThat(batch.get(0).reversedAt()).isEqualTo(REVERSED_AT);
        assertThat(distributorBatch).hasSize(1);

        ArgumentCaptor<Wrapper<CommissionRecordEntity>> countCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper, org.mockito.Mockito.times(2)).selectCount(countCaptor.capture());
        QueryWrapper<CommissionRecordEntity> firstCount =
                (QueryWrapper<CommissionRecordEntity>) countCaptor.getAllValues().get(0);
        QueryWrapper<CommissionRecordEntity> secondCount =
                (QueryWrapper<CommissionRecordEntity>) countCaptor.getAllValues().get(1);
        assertThat(firstCount.getSqlSegment())
                .contains("reversed_at >=").contains("reversed_at <")
                .doesNotContain("ORDER BY");
        assertThat(secondCount.getSqlSegment())
                .contains("beneficiary_distributor_id");
        assertThat(secondCount.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);

        ArgumentCaptor<Page<CommissionRecordEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<CommissionRecordEntity>> pageWrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper, org.mockito.Mockito.times(2))
                .selectPage(pageCaptor.capture(), pageWrapperCaptor.capture());
        assertThat(pageCaptor.getAllValues().get(0).getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getAllValues().get(0).getSize()).isEqualTo(500);
        QueryWrapper<CommissionRecordEntity> firstPage =
                (QueryWrapper<CommissionRecordEntity>) pageWrapperCaptor.getAllValues().get(0);
        QueryWrapper<CommissionRecordEntity> secondPage =
                (QueryWrapper<CommissionRecordEntity>) pageWrapperCaptor.getAllValues().get(1);
        assertThat(firstPage.getSqlSegment())
                .contains("reversed_at >=").contains("reversed_at <")
                .contains("ORDER BY reversed_at ASC,id ASC");
        assertThat(secondPage.getSqlSegment()).contains("beneficiary_distributor_id");
        assertThat(secondPage.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);
    }

    @Test
    @SuppressWarnings("unchecked")
    void countAndBatchReversalsShareFilters() {
        when(commissionReversalMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        when(commissionReversalMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CommissionReversalEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(reversal(801L, 100L)));
            pageArg.setTotal(2L);
            return pageArg;
        });
        CommissionReversalQuery query = new CommissionReversalQuery(
                ORDER_ID, REVERSE_ORDER_ID, OTHER_DISTRIBUTOR_ID, ReversalSourceStatus.FROZEN,
                "createdAt", FROM, TO, 1, 20, "reversalAmount", "asc");

        assertThat(service.countReversals(query)).isEqualTo(2L);
        assertThat(service.countDistributorReversals(MY_DISTRIBUTOR_ID, query)).isEqualTo(2L);
        assertThat(service.listReversalBatch(query, 1, 1000)).hasSize(1);
        assertThat(service.listDistributorReversalBatch(MY_DISTRIBUTOR_ID, query, 1, 1000)).hasSize(1);

        ArgumentCaptor<Wrapper<CommissionReversalEntity>> countCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionReversalMapper, org.mockito.Mockito.times(2)).selectCount(countCaptor.capture());
        QueryWrapper<CommissionReversalEntity> firstReversalCount =
                (QueryWrapper<CommissionReversalEntity>) countCaptor.getAllValues().get(0);
        assertThat(firstReversalCount.getSqlSegment())
                .contains("created_at >=").contains("created_at <")
                .doesNotContain("ORDER BY");
        ArgumentCaptor<Wrapper<CommissionReversalEntity>> pageCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionReversalMapper, org.mockito.Mockito.times(2))
                .selectPage(any(Page.class), pageCaptor.capture());
        QueryWrapper<CommissionReversalEntity> firstReversalPage =
                (QueryWrapper<CommissionReversalEntity>) pageCaptor.getAllValues().get(0);
        QueryWrapper<CommissionReversalEntity> secondReversalPage =
                (QueryWrapper<CommissionReversalEntity>) pageCaptor.getAllValues().get(1);
        assertThat(firstReversalPage.getSqlSegment())
                .contains("ORDER BY reversal_amount ASC,id ASC");
        assertThat(secondReversalPage.getSqlSegment()).contains("beneficiary_distributor_id");
        assertThat(secondReversalPage.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);
    }

    @Test
    void batchMethodsRejectInvalidBatchPage() {
        CommissionRecordQuery recordQuery = new CommissionRecordQuery(
                null, null, null, null, null, null, null, 1, 20, null, null);
        CommissionReversalQuery reversalQuery = new CommissionReversalQuery(
                null, null, null, null, null, null, null, 1, 20, null, null);
        assertBadRequest(() -> service.listRecordBatch(recordQuery, 0, 100));
        assertBadRequest(() -> service.listRecordBatch(recordQuery, 1, 0));
        assertBadRequest(() -> service.listReversalBatch(reversalQuery, 0, 100));
        assertBadRequest(() -> service.listReversalBatch(reversalQuery, 1, 0));
        verifyNoInteractions(commissionRecordMapper, commissionReversalMapper);
    }

    private static void assertBadRequest(ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @FunctionalInterface
    private interface ThrowingCallable extends org.assertj.core.api.ThrowableAssert.ThrowingCallable {
    }

    private static CommissionRecordEntity record() {
        CommissionRecordEntity entity = new CommissionRecordEntity();
        entity.setId(RECORD_ID);
        entity.setTenantId(TENANT_ID);
        entity.setOrderId(ORDER_ID);
        entity.setOrderItemId(ORDER_ITEM_ID);
        entity.setBeneficiaryDistributorId(MY_DISTRIBUTOR_ID);
        entity.setCommissionType(CommissionType.DIRECT);
        entity.setDepthLevel(1);
        entity.setCommissionableAmount(10000L);
        entity.setRateBps(500);
        entity.setCommissionAmount(500L);
        entity.setReversedAmount(100L);
        entity.setStatus(CommissionStatus.SETTLED);
        entity.setSettledAt(NOW);
        entity.setReversedAt(REVERSED_AT);
        entity.setCreatedAt(FROM);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private static CommissionReversalEntity reversal(long id, long amount) {
        CommissionReversalEntity entity = new CommissionReversalEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setReverseOrderId(REVERSE_ORDER_ID);
        entity.setOrderId(ORDER_ID);
        entity.setOrderItemId(ORDER_ITEM_ID);
        entity.setCommissionRecordId(RECORD_ID);
        entity.setBeneficiaryDistributorId(MY_DISTRIBUTOR_ID);
        entity.setReversalAmount(amount);
        entity.setSourceStatus(ReversalSourceStatus.FROZEN);
        entity.setCreatedAt(FROM);
        entity.setUpdatedAt(NOW);
        return entity;
    }
}
