package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.order.domain.AttributionSnapshotEntity;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.order.infrastructure.mapper.AttributionSnapshotMapper;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderQueryFacadeImplTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final long DISTRIBUTOR_ID = 55L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);

    private DistributionOrderMapper distributionOrderMapper;
    private OrderItemMapper orderItemMapper;
    private AttributionSnapshotMapper attributionSnapshotMapper;
    private ReverseOrderMapper reverseOrderMapper;
    private OrderQueryFacadeImpl facade;

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        distributionOrderMapper = mock(DistributionOrderMapper.class);
        orderItemMapper = mock(OrderItemMapper.class);
        attributionSnapshotMapper = mock(AttributionSnapshotMapper.class);
        reverseOrderMapper = mock(ReverseOrderMapper.class);
        TenantOrderQueryService tenantOrderQueryService = new TenantOrderQueryService(distributionOrderMapper,
                orderItemMapper, attributionSnapshotMapper, reverseOrderMapper, new ObjectMapper());
        facade = new OrderQueryFacadeImpl(distributionOrderMapper, tenantOrderQueryService);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void searchOrdersRejectsPageSizeAboveFiftyAndInvalidTenant() {
        OrderQueryFacade.OrderSearchQuery query =
                new OrderQueryFacade.OrderSearchQuery(null, null, null, null, null, 1, 51);

        assertThatThrownBy(() -> facade.searchOrders(TENANT_ID, query))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.searchOrders(TENANT_ID,
                new OrderQueryFacade.OrderSearchQuery(null, null, null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.searchOrders(0L, query))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.searchReverseOrders(TENANT_ID,
                new OrderQueryFacade.ReverseOrderSearchQuery(null, null, null, null, 1, 51)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(distributionOrderMapper, reverseOrderMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchOrdersBindsTenantAppliesFiltersAndOmitsBuyerPii() {
        DistributionOrderEntity order = order(ORDER_ID, OrderStatus.PAID);
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(order));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<OrderQueryFacade.OrderSummary> page = facade.searchOrders(TENANT_ID,
                new OrderQueryFacade.OrderSearchQuery(OrderStatus.PAID, false, DISTRIBUTOR_ID, FROM, TO, 2, 10));

        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        OrderQueryFacade.OrderSummary summary = page.items().get(0);
        assertThat(summary.orderId()).isEqualTo(ORDER_ID);
        assertThat(summary.orderNo()).isEqualTo("ORD-1001");
        assertThat(summary.distributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(summary.expectedSettleAt()).isEqualTo(NOW.plusDays(7));
        assertThat(Arrays.stream(OrderQueryFacade.OrderSummary.class.getRecordComponents())
                .map(RecordComponent::getName))
                .noneMatch(name -> name.toLowerCase().contains("buyer"));

        ArgumentCaptor<Wrapper<DistributionOrderEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectPage(any(Page.class), captor.capture());
        QueryWrapper<DistributionOrderEntity> wrapper = (QueryWrapper<DistributionOrderEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id")
                .contains("distributor_id")
                .contains("order_status")
                .contains("settlement_hold")
                .contains("created_at >= #{")
                .contains("created_at < #{");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, DISTRIBUTOR_ID, OrderStatus.PAID, false);
    }

    @Test
    void searchOrdersDefaultsToPageOneSizeTwenty() {
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        PageResult<OrderQueryFacade.OrderSummary> page = facade.searchOrders(TENANT_ID, null);

        assertThat(page.pageNo()).isEqualTo(1);
        assertThat(page.pageSize()).isEqualTo(20);
    }

    @Test
    void getOrderDetailReturnsItemsSnapshotAndExpectedSettleAt() {
        DistributionOrderEntity order = order(ORDER_ID, OrderStatus.RECEIVED);
        OrderItemEntity item = new OrderItemEntity();
        item.setId(11L);
        item.setOrderId(ORDER_ID);
        item.setExternalItemId("item-1");
        item.setExternalSkuId("sku-1");
        item.setExternalCategoryId("cat-1");
        item.setSkuName("商品A");
        item.setQuantity(2);
        item.setPaidAmount(19000L);
        item.setCommissionableAmount(18000L);
        item.setRefundedQuantity(0);
        item.setRefundedAmount(0L);
        item.setCreatedAt(NOW);
        AttributionSnapshotEntity snapshot = new AttributionSnapshotEntity();
        snapshot.setId(21L);
        snapshot.setOrderId(ORDER_ID);
        snapshot.setDirectDistributorId(DISTRIBUTOR_ID);
        snapshot.setSelfPurchaseEnabled(false);
        snapshot.setRuleVersion("v1");
        snapshot.setChainJson("[{\"distributorId\":55,\"level\":0,\"tierId\":3,\"tierLevel\":2,\"status\":\"ACTIVE\"}]");
        snapshot.setCreatedAt(NOW);
        ReverseOrderEntity reverse = reverse(2001L, ReverseOrderStatus.PROCESSING);
        when(distributionOrderMapper.selectOne(any())).thenReturn(order);
        when(orderItemMapper.selectList(any())).thenReturn(List.of(item));
        when(attributionSnapshotMapper.selectOne(any())).thenReturn(snapshot);
        when(reverseOrderMapper.selectList(any())).thenReturn(List.of(reverse));

        OrderQueryFacade.OrderDetail detail = facade.getOrderDetail(TENANT_ID, ORDER_ID);

        assertThat(detail.order().orderId()).isEqualTo(ORDER_ID);
        assertThat(detail.order().expectedSettleAt()).isEqualTo(NOW.plusDays(7));
        assertThat(detail.items()).singleElement().satisfies(row -> {
            assertThat(row.skuName()).isEqualTo("商品A");
            assertThat(row.quantity()).isEqualTo(2);
        });
        assertThat(detail.attributionSnapshot().snapshotId()).isEqualTo(21L);
        assertThat(detail.attributionSnapshot().chain()).singleElement().satisfies(node -> {
            assertThat(node.distributorId()).isEqualTo(DISTRIBUTOR_ID);
            assertThat(node.status()).isEqualTo("ACTIVE");
        });
        assertThat(detail.reverseOrders()).singleElement().satisfies(row -> {
            assertThat(row.orderNo()).isEqualTo("ORD-1001");
            assertThat(row.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
            assertThat(row.settlementHold()).isFalse();
            assertThat(row.expectedSettleAt()).isEqualTo(NOW.plusDays(7));
        });
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void getOrderDetailRejectsMissingOrderAndInvalidTenant() {
        when(distributionOrderMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> facade.getOrderDetail(TENANT_ID, 404L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        assertThatThrownBy(() -> facade.getOrderDetail(0L, ORDER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchReverseOrdersReturnsAssociatedOriginalOrderAndBindsTenant() {
        ReverseOrderEntity reverse = reverse(2001L, ReverseOrderStatus.PROCESSING);
        DistributionOrderEntity order = order(ORDER_ID, OrderStatus.RECEIVED);
        when(reverseOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            Page<ReverseOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(reverse));
            pageArg.setTotal(1L);
            return pageArg;
        });
        when(distributionOrderMapper.selectList(any())).thenReturn(List.of(order));

        PageResult<OrderQueryFacade.ReverseOrderSummary> page = facade.searchReverseOrders(TENANT_ID,
                new OrderQueryFacade.ReverseOrderSearchQuery(ReverseOrderStatus.PROCESSING, ORDER_ID,
                        FROM, TO, 1, 20));

        assertThat(page.total()).isEqualTo(1L);
        OrderQueryFacade.ReverseOrderSummary summary = page.items().get(0);
        assertThat(summary.reverseOrderId()).isEqualTo(2001L);
        assertThat(summary.orderId()).isEqualTo(ORDER_ID);
        assertThat(summary.orderNo()).isEqualTo("ORD-1001");
        assertThat(summary.distributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(summary.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(summary.settlementHold()).isFalse();
        assertThat(summary.expectedSettleAt()).isEqualTo(NOW.plusDays(7));
        assertThat(summary.status()).isEqualTo(ReverseOrderStatus.PROCESSING);

        ArgumentCaptor<Wrapper<ReverseOrderEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(reverseOrderMapper).selectPage(any(Page.class), captor.capture());
        QueryWrapper<ReverseOrderEntity> wrapper = (QueryWrapper<ReverseOrderEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id")
                .contains("order_id")
                .contains("status")
                .contains("created_at >= #{");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, ORDER_ID, ReverseOrderStatus.PROCESSING);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void countsFilterTenantAndTargetStates() {
        when(reverseOrderMapper.selectCount(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return 2L;
        });
        when(distributionOrderMapper.selectCount(any())).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return 4L;
        });

        assertThat(facade.countProcessingReverseOrders(TENANT_ID)).isEqualTo(2L);
        assertThat(facade.countSettlementHoldOrders(TENANT_ID)).isEqualTo(4L);

        ArgumentCaptor<Wrapper<ReverseOrderEntity>> reverseCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(reverseOrderMapper).selectCount(reverseCaptor.capture());
        QueryWrapper<ReverseOrderEntity> reverseWrapper = (QueryWrapper<ReverseOrderEntity>) reverseCaptor.getValue();
        assertThat(reverseWrapper.getSqlSegment()).contains("tenant_id").contains("status");
        assertThat(reverseWrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, ReverseOrderStatus.PROCESSING);

        ArgumentCaptor<Wrapper<DistributionOrderEntity>> orderCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectCount(orderCaptor.capture());
        QueryWrapper<DistributionOrderEntity> orderWrapper = (QueryWrapper<DistributionOrderEntity>) orderCaptor.getValue();
        assertThat(orderWrapper.getSqlSegment()).contains("tenant_id").contains("settlement_hold");
        assertThat(orderWrapper.getParamNameValuePairs().values()).contains(TENANT_ID, true);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    private static DistributionOrderEntity order(long id, OrderStatus status) {
        DistributionOrderEntity entity = new DistributionOrderEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setOrderNo("ORD-" + id);
        entity.setExternalOrderNo("EXT-" + id);
        entity.setChannelCode("MALL");
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setBuyerExternalId("BUYER-SECRET");
        entity.setIsSelfPurchase(false);
        entity.setTotalPaidAmount(20000L);
        entity.setFreightAmount(1000L);
        entity.setCommissionableAmount(18000L);
        entity.setRefundedAmount(0L);
        entity.setOrderStatus(status);
        entity.setSettlementHold(false);
        entity.setPaidAt(NOW.minusDays(1));
        entity.setShippedAt(NOW.minusHours(12));
        entity.setReceivedAt(NOW.minusHours(6));
        entity.setExpectedSettleAt(NOW.plusDays(7));
        entity.setCreatedAt(NOW.minusDays(1));
        return entity;
    }

    private static ReverseOrderEntity reverse(long id, ReverseOrderStatus status) {
        ReverseOrderEntity entity = new ReverseOrderEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setReverseNo("REV-" + id);
        entity.setExternalReverseNo("EXTREV-" + id);
        entity.setOrderId(ORDER_ID);
        entity.setReverseType(ReverseType.REFUND_ONLY);
        entity.setStatus(status);
        entity.setRefundAmount(5000L);
        entity.setHasItemDetail(true);
        entity.setAppliedAt(NOW);
        entity.setCreatedAt(NOW);
        return entity;
    }
}
