package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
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
import com.ld.dms.order.infrastructure.mapper.OrderItemRowEntity;
import com.ld.dms.order.infrastructure.mapper.OrderItemRowQuery;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderQueryServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final long REVERSE_ID = 2001L;
    private static final long MY_DISTRIBUTOR_ID = 55L;
    private static final long OTHER_DISTRIBUTOR_ID = 66L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);

    private DistributionOrderMapper distributionOrderMapper;
    private OrderItemMapper orderItemMapper;
    private AttributionSnapshotMapper attributionSnapshotMapper;
    private ReverseOrderMapper reverseOrderMapper;
    private ObjectMapper objectMapper;
    private TenantOrderQueryService tenantOrderQueryService;
    private DistributorOrderQueryService distributorOrderQueryService;
    private OrderQueryFacadeImpl orderQueryFacade;

    @BeforeEach
    void setUp() {
        distributionOrderMapper = mock(DistributionOrderMapper.class);
        orderItemMapper = mock(OrderItemMapper.class);
        attributionSnapshotMapper = mock(AttributionSnapshotMapper.class);
        reverseOrderMapper = mock(ReverseOrderMapper.class);
        objectMapper = new ObjectMapper();
        tenantOrderQueryService = new TenantOrderQueryService(distributionOrderMapper, orderItemMapper,
                attributionSnapshotMapper, reverseOrderMapper, objectMapper);
        distributorOrderQueryService = new DistributorOrderQueryService(distributionOrderMapper,
                orderItemMapper, reverseOrderMapper);
        orderQueryFacade = new OrderQueryFacadeImpl(distributionOrderMapper, tenantOrderQueryService);
        TenantContext.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void listOrdersRejectsPageSizeAboveOneHundred() {
        TenantOrderListQuery query = new TenantOrderListQuery(null, null, null, null, null,
                null, null, 1, 101);

        assertThatThrownBy(() -> tenantOrderQueryService.listOrders(query))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(distributionOrderMapper);
    }

    @Test
    void listOrdersRejectsInvalidPageNoAndTimeRange() {
        assertThatThrownBy(() -> tenantOrderQueryService.listOrders(
                new TenantOrderListQuery(null, null, null, null, null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> tenantOrderQueryService.listOrders(
                new TenantOrderListQuery(null, null, null, null, null, NOW, NOW, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(distributionOrderMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listOrdersAppliesTenantFiltersAndHalfOpenRange() {
        DistributionOrderEntity order = order(ORDER_ID, MY_DISTRIBUTOR_ID, OrderStatus.PAID);
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(order));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<OrderSummaryView> page = tenantOrderQueryService.listOrders(
                new TenantOrderListQuery("ORD", "EXT", MY_DISTRIBUTOR_ID, OrderStatus.PAID, false,
                        FROM, TO, 2, 10));

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        assertThat(page.items()).hasSize(1);
        OrderSummaryView view = page.items().get(0);
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.orderNo()).isEqualTo("ORD-1001");
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.buyerExternalId()).isEqualTo("BUYER-1001");
        assertThat(view.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(view.settlementHold()).isFalse();
        assertThat(view.paidAt()).isEqualTo(NOW.minusDays(1));
        assertThat(view.shippedAt()).isEqualTo(NOW.minusHours(12));
        assertThat(view.receivedAt()).isEqualTo(NOW.minusHours(6));
        assertThat(view.expectedSettleAt()).isEqualTo(NOW.plusDays(7));
        assertThat(view.settledAt()).isEqualTo(NOW.minusHours(1));
        assertThat(view.closedAt()).isEqualTo(NOW);

        ArgumentCaptor<Page<DistributionOrderEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<DistributionOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(10);
        QueryWrapper<DistributionOrderEntity> pageWrapper =
                (QueryWrapper<DistributionOrderEntity>) wrapperCaptor.getValue();
        assertThat(pageWrapper.getSqlSegment())
                .contains("tenant_id").contains("order_no LIKE").contains("external_order_no LIKE")
                .contains("distributor_id").contains("order_status").contains("settlement_hold")
                .contains("created_at >= #{").contains("created_at < #{")
                .contains("ORDER BY created_at DESC,id DESC")
                .doesNotContain("LIMIT");
        assertThat(pageWrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, "%ORD%", "%EXT%", MY_DISTRIBUTOR_ID, OrderStatus.PAID, false, FROM, TO);
        verify(distributionOrderMapper, never()).selectCount(any(Wrapper.class));
        verify(distributionOrderMapper, never()).selectList(any(Wrapper.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listOrdersReturnsEmptyPageWhenNoRows() {
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        PageResult<OrderSummaryView> page = tenantOrderQueryService.listOrders(
                new TenantOrderListQuery(null, null, null, null, null, null, null, 1, 20));

        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isEqualTo(0L);
        verify(distributionOrderMapper, never()).selectCount(any(Wrapper.class));
    }

    @Test
    void getReverseOrderReturnsSummaryAndThrowsNotFoundWhenMissing() {
        ReverseOrderEntity reverse = reverse(REVERSE_ID, ORDER_ID, ReverseOrderStatus.REFUNDED);
        when(reverseOrderMapper.selectOne(any(Wrapper.class))).thenReturn(reverse);
        when(distributionOrderMapper.selectOne(any(Wrapper.class)))
                .thenReturn(order(ORDER_ID, MY_DISTRIBUTOR_ID, OrderStatus.SETTLED));

        ReverseOrderSummaryView view = tenantOrderQueryService.getReverseOrder(REVERSE_ID);

        assertThat(view.reverseOrderId()).isEqualTo(REVERSE_ID);
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.status()).isEqualTo(ReverseOrderStatus.REFUNDED);

        when(reverseOrderMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        assertThatThrownBy(() -> tenantOrderQueryService.getReverseOrder(404L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void getOrderItemReturnsRowAndThrowsNotFoundWhenMissing() {
        OrderItemRowEntity row = itemRowEntity(3001L, ORDER_ID);
        when(orderItemMapper.selectItemRowById(TENANT_ID, 3001L)).thenReturn(row);

        OrderItemRowView view = tenantOrderQueryService.getOrderItem(3001L);

        assertThat(view.itemId()).isEqualTo(3001L);
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.skuName()).isEqualTo("SKU-A");
        assertThat(view.orderNo()).isEqualTo("ORD-" + ORDER_ID);

        when(orderItemMapper.selectItemRowById(TENANT_ID, 404L)).thenReturn(null);
        assertThatThrownBy(() -> tenantOrderQueryService.getOrderItem(404L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void getOrderDetailThrowsNotFoundWhenOrderMissing() {
        when(distributionOrderMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> tenantOrderQueryService.getOrderDetail(ORDER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verifyNoInteractions(orderItemMapper, attributionSnapshotMapper, reverseOrderMapper);
    }

    @Test
    void getOrderDetailLoadsItemsSnapshotChainAndReverseOrders() {
        DistributionOrderEntity order = order(ORDER_ID, MY_DISTRIBUTOR_ID, OrderStatus.RECEIVED);
        OrderItemEntity item = item(3001L, ORDER_ID);
        AttributionSnapshotEntity snapshot = snapshot(ORDER_ID);
        snapshot.setChainJson("[{\"distributorId\":55,\"level\":0,\"tierId\":3,\"tierLevel\":2,\"status\":\"ACTIVE\"},"
                + "{\"distributorId\":9,\"level\":1,\"tierId\":null,\"tierLevel\":1,\"status\":\"FROZEN\"}]");
        ReverseOrderEntity reverse = reverse(REVERSE_ID, ORDER_ID, ReverseOrderStatus.REFUNDED);
        when(distributionOrderMapper.selectOne(any(Wrapper.class))).thenReturn(order);
        when(orderItemMapper.selectList(any(Wrapper.class))).thenReturn(List.of(item));
        when(attributionSnapshotMapper.selectOne(any(Wrapper.class))).thenReturn(snapshot);
        when(reverseOrderMapper.selectList(any(Wrapper.class))).thenReturn(List.of(reverse));

        OrderDetailView detail = tenantOrderQueryService.getOrderDetail(ORDER_ID);

        assertThat(detail.order().orderId()).isEqualTo(ORDER_ID);
        assertThat(detail.order().buyerExternalId()).isEqualTo("BUYER-1001");
        assertThat(detail.items()).hasSize(1);
        assertThat(detail.items().get(0).orderItemId()).isEqualTo(3001L);
        assertThat(detail.items().get(0).skuName()).isEqualTo("SKU-A");
        assertThat(detail.attributionSnapshot()).isNotNull();
        assertThat(detail.attributionSnapshot().directDistributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(detail.attributionSnapshot().selfPurchaseEnabled()).isTrue();
        assertThat(detail.attributionSnapshot().chain()).hasSize(2);
        assertThat(detail.attributionSnapshot().chain().get(0))
                .isEqualTo(new AttributionNodeView(55L, 0, 3L, 2, "ACTIVE"));
        assertThat(detail.attributionSnapshot().chain().get(1))
                .isEqualTo(new AttributionNodeView(9L, 1, null, 1, "FROZEN"));
        assertThat(detail.reverseOrders()).hasSize(1);
        assertThat(detail.reverseOrders().get(0).reverseOrderId()).isEqualTo(REVERSE_ID);
        assertThat(detail.reverseOrders().get(0).distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(detail.reverseOrders().get(0).status()).isEqualTo(ReverseOrderStatus.REFUNDED);
    }

    @Test
    void listReverseOrdersRejectsInvalidPageAndAppliesFilters() {
        assertThatThrownBy(() -> tenantOrderQueryService.listReverseOrders(
                new TenantReverseOrderListQuery(null, null, null, null, null, null, null, 1, 101)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        ReverseOrderEntity reverse = reverse(REVERSE_ID, ORDER_ID, ReverseOrderStatus.PROCESSING);
        when(reverseOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<ReverseOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(reverse));
            pageArg.setTotal(1L);
            return pageArg;
        });
        when(distributionOrderMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(order(ORDER_ID, MY_DISTRIBUTOR_ID, OrderStatus.SETTLED)));

        PageResult<ReverseOrderSummaryView> page = tenantOrderQueryService.listReverseOrders(
                new TenantReverseOrderListQuery("REV", "EXT-REV", ORDER_ID,
                        ReverseOrderStatus.PROCESSING, ReverseType.RETURN_REFUND, FROM, TO, 1, 20));

        assertThat(page.items()).hasSize(1);
        ReverseOrderSummaryView view = page.items().get(0);
        assertThat(view.reverseOrderId()).isEqualTo(REVERSE_ID);
        assertThat(view.reverseNo()).isEqualTo("REV-2001");
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.reverseType()).isEqualTo(ReverseType.RETURN_REFUND);
        assertThat(view.status()).isEqualTo(ReverseOrderStatus.PROCESSING);
        assertThat(view.hasItemDetail()).isTrue();
        assertThat(view.appliedAt()).isEqualTo(NOW.minusDays(1));
        assertThat(view.refundedAt()).isEqualTo(NOW);
        assertThat(view.closedAt()).isEqualTo(NOW.plusHours(1));

        ArgumentCaptor<Page<ReverseOrderEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<ReverseOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(reverseOrderMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(1);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(20);
        QueryWrapper<ReverseOrderEntity> wrapper = (QueryWrapper<ReverseOrderEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("reverse_no LIKE").contains("external_reverse_no LIKE")
                .contains("order_id").contains("status").contains("reverse_type")
                .contains("created_at >= #{").contains("created_at < #{")
                .contains("ORDER BY created_at DESC,id DESC")
                .doesNotContain("LIMIT");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, "%REV%", "%EXT-REV%", ORDER_ID,
                        ReverseOrderStatus.PROCESSING, ReverseType.RETURN_REFUND, FROM, TO);
        verify(reverseOrderMapper, never()).selectCount(any(Wrapper.class));
    }

    @Test
    void listMyOrdersRejectsInvalidPagination() {
        assertThatThrownBy(() -> distributorOrderQueryService.listMyOrders(MY_DISTRIBUTOR_ID,
                new DistributorOrderListQuery(null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(distributionOrderMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listMyOrdersFiltersOnlyCurrentDistributorAndOmitsBuyerExternalId() {
        DistributionOrderEntity order = order(ORDER_ID, MY_DISTRIBUTOR_ID, OrderStatus.SETTLED);
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(order));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<DistributorOrderSummaryView> page = distributorOrderQueryService.listMyOrders(
                MY_DISTRIBUTOR_ID, new DistributorOrderListQuery(OrderStatus.SETTLED, FROM, TO, 1, 20));

        assertThat(page.items()).hasSize(1);
        DistributorOrderSummaryView view = page.items().get(0);
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.paidAt()).isEqualTo(NOW.minusDays(1));
        assertThat(view.shippedAt()).isEqualTo(NOW.minusHours(12));
        assertThat(view.closedAt()).isEqualTo(NOW);
        assertThat(componentNames(DistributorOrderSummaryView.class))
                .doesNotContain("buyerExternalId", "attributionChain", "attributionSnapshot");

        ArgumentCaptor<Page<DistributionOrderEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<DistributionOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(1);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(20);
        QueryWrapper<DistributionOrderEntity> wrapper =
                (QueryWrapper<DistributionOrderEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("distributor_id")
                .contains("order_status").contains("created_at >= #{").contains("created_at < #{")
                .contains("ORDER BY created_at DESC,id DESC")
                .doesNotContain("LIMIT");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID, OrderStatus.SETTLED, FROM, TO)
                .doesNotContain("BUYER-1001");
        verify(distributionOrderMapper, never()).selectCount(any(Wrapper.class));
    }

    @Test
    void getMyOrderDetailThrowsNotFoundForOtherDistributorsOrder() {
        DistributionOrderEntity otherOrder = order(ORDER_ID, OTHER_DISTRIBUTOR_ID, OrderStatus.PAID);
        when(distributionOrderMapper.selectOne(any(Wrapper.class))).thenReturn(otherOrder);

        assertThatThrownBy(() -> distributorOrderQueryService.getMyOrderDetail(MY_DISTRIBUTOR_ID, ORDER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verifyNoInteractions(orderItemMapper, reverseOrderMapper);
    }

    @Test
    void getMyOrderDetailThrowsNotFoundWhenMissing() {
        when(distributionOrderMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> distributorOrderQueryService.getMyOrderDetail(MY_DISTRIBUTOR_ID, ORDER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void getMyOrderDetailReturnsOwnOrderWithoutBuyerExternalIdOrAttributionSnapshot() {
        DistributionOrderEntity order = order(ORDER_ID, MY_DISTRIBUTOR_ID, OrderStatus.RECEIVED);
        OrderItemEntity item = item(3001L, ORDER_ID);
        ReverseOrderEntity reverse = reverse(REVERSE_ID, ORDER_ID, ReverseOrderStatus.CLOSED);
        when(distributionOrderMapper.selectOne(any(Wrapper.class))).thenReturn(order);
        when(orderItemMapper.selectList(any(Wrapper.class))).thenReturn(List.of(item));
        when(reverseOrderMapper.selectList(any(Wrapper.class))).thenReturn(List.of(reverse));

        DistributorOrderDetailView detail =
                distributorOrderQueryService.getMyOrderDetail(MY_DISTRIBUTOR_ID, ORDER_ID);

        assertThat(detail.order().orderId()).isEqualTo(ORDER_ID);
        assertThat(detail.items()).hasSize(1);
        assertThat(detail.reverseOrders()).hasSize(1);
        assertThat(detail.reverseOrders().get(0).status()).isEqualTo(ReverseOrderStatus.CLOSED);
        assertThat(componentNames(DistributorOrderDetailView.class))
                .containsExactly("order", "items", "reverseOrders");
        assertThat(componentNames(DistributorOrderSummaryView.class))
                .doesNotContain("buyerExternalId", "attributionChain", "attributionSnapshot");
        verifyNoInteractions(attributionSnapshotMapper);
    }

    @Test
    void orderQueryFacadeChecksTenantAndChannelConsistency() {
        when(distributionOrderMapper.selectCount(any(Wrapper.class))).thenReturn(1L);

        boolean exists = orderQueryFacade.existsByExternalOrderNo(9L, "MALL", "EXT-1001");

        assertThat(exists).isTrue();
        assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
        ArgumentCaptor<Wrapper<DistributionOrderEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectCount(captor.capture());
        QueryWrapper<DistributionOrderEntity> wrapper = (QueryWrapper<DistributionOrderEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("channel_code").contains("external_order_no");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(9L, "MALL", "EXT-1001")
                .doesNotContain(TENANT_ID);
    }

    @Test
    void orderQueryFacadeReturnsFalseWhenMissingOrBlankAndRejectsInvalidTenant() {
        when(distributionOrderMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        assertThat(orderQueryFacade.existsByExternalOrderNo(TENANT_ID, "MALL", "EXT-404")).isFalse();
        assertThat(orderQueryFacade.existsByExternalOrderNo(TENANT_ID, " ", "EXT-404")).isFalse();
        assertThat(orderQueryFacade.existsByExternalOrderNo(TENANT_ID, "MALL", null)).isFalse();
        assertThatThrownBy(() -> orderQueryFacade.existsByExternalOrderNo(0L, "MALL", "EXT-404"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(distributionOrderMapper, times(1)).selectCount(any(Wrapper.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listOrdersSupportsTimeFieldSortByAndSortDirWhitelist() {
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        tenantOrderQueryService.listOrders(new TenantOrderListQuery(null, null, null, null, null,
                FROM, TO, "paidAt", "totalPaidAmount", "ASC", 1, 20));

        ArgumentCaptor<Wrapper<DistributionOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<DistributionOrderEntity> wrapper =
                (QueryWrapper<DistributionOrderEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("paid_at >= #{").contains("paid_at < #{")
                .contains("ORDER BY total_paid_amount ASC,id ASC");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listOrdersSupportsOrderIdSort() {
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        tenantOrderQueryService.listOrders(new TenantOrderListQuery(null, null, null, null, null,
                null, null, null, "orderId", "DESC", 1, 20));

        ArgumentCaptor<Wrapper<DistributionOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment()).contains("ORDER BY id DESC");
    }

    @Test
    void listOrdersRejectsUnknownTimeFieldSortByAndSortDir() {
        assertThatThrownBy(() -> tenantOrderQueryService.listOrders(new TenantOrderListQuery(
                null, null, null, null, null, null, null, "updatedAt", null, null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> tenantOrderQueryService.listOrders(new TenantOrderListQuery(
                null, null, null, null, null, null, null, null, "created_at", null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> tenantOrderQueryService.listOrders(new TenantOrderListQuery(
                null, null, null, null, null, null, null, null, null, "UP", 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(distributionOrderMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listReverseOrdersSupportsTimeFieldSortByAndRejectsInvalid() {
        when(reverseOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<ReverseOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        tenantOrderQueryService.listReverseOrders(new TenantReverseOrderListQuery(null, null, null,
                null, null, FROM, TO, "appliedAt", "refundAmount", "asc", 1, 20));

        ArgumentCaptor<Wrapper<ReverseOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(reverseOrderMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<ReverseOrderEntity> wrapper = (QueryWrapper<ReverseOrderEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("applied_at >= #{").contains("applied_at < #{")
                .contains("ORDER BY refund_amount ASC,id ASC");

        assertThatThrownBy(() -> tenantOrderQueryService.listReverseOrders(new TenantReverseOrderListQuery(
                null, null, null, null, null, null, null, "paidAt", null, null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> tenantOrderQueryService.listReverseOrders(new TenantReverseOrderListQuery(
                null, null, null, null, null, null, null, null, "totalPaidAmount", null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listMyOrdersSupportsTimeFieldSortByAndRejectsInvalid() {
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        distributorOrderQueryService.listMyOrders(MY_DISTRIBUTOR_ID, new DistributorOrderListQuery(
                null, FROM, TO, "settledAt", "commissionableAmount", "ASC", 1, 20));

        ArgumentCaptor<Wrapper<DistributionOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<DistributionOrderEntity> wrapper =
                (QueryWrapper<DistributionOrderEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("settled_at >= #{").contains("settled_at < #{")
                .contains("ORDER BY commissionable_amount ASC,id ASC");

        assertThatThrownBy(() -> distributorOrderQueryService.listMyOrders(MY_DISTRIBUTOR_ID,
                new DistributorOrderListQuery(null, null, null, "closedAt", "bogus", null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    @SuppressWarnings("unchecked")
    void countAndBatchQueriesReuseOrderFiltersAndValidateBatchSize() {
        when(distributionOrderMapper.selectCount(any(Wrapper.class))).thenReturn(3L);
        when(reverseOrderMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        when(distributionOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<DistributionOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(order(ORDER_ID, MY_DISTRIBUTOR_ID, OrderStatus.PAID)));
            return pageArg;
        });
        when(reverseOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<ReverseOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(reverse(REVERSE_ID, ORDER_ID, ReverseOrderStatus.REFUNDED)));
            return pageArg;
        });

        TenantOrderListQuery orderQuery = new TenantOrderListQuery("ORD", null, MY_DISTRIBUTOR_ID,
                OrderStatus.PAID, false, FROM, TO, "shippedAt", "paidAt", "ASC", 1, 20);
        assertThat(tenantOrderQueryService.countOrders(orderQuery)).isEqualTo(3L);
        assertThat(tenantOrderQueryService.listOrdersBatch(orderQuery, 2, 1000))
                .extracting(OrderSummaryView::orderId).containsExactly(ORDER_ID);

        TenantReverseOrderListQuery reverseQuery = new TenantReverseOrderListQuery(null, null, null,
                ReverseOrderStatus.REFUNDED, null, FROM, TO, "refundedAt", "closedAt", "DESC", 1, 20);
        assertThat(tenantOrderQueryService.countReverseOrders(reverseQuery)).isEqualTo(2L);
        assertThat(tenantOrderQueryService.listReverseOrdersBatch(reverseQuery, 1, 500))
                .extracting(ReverseOrderSummaryView::reverseOrderId).containsExactly(REVERSE_ID);

        ArgumentCaptor<Page<DistributionOrderEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<DistributionOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributionOrderMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(1000);
        QueryWrapper<DistributionOrderEntity> batchWrapper =
                (QueryWrapper<DistributionOrderEntity>) wrapperCaptor.getValue();
        assertThat(batchWrapper.getSqlSegment())
                .contains("shipped_at >= #{").contains("shipped_at < #{")
                .contains("ORDER BY paid_at ASC,id ASC");
        assertThat(batchWrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, "%ORD%", MY_DISTRIBUTOR_ID, OrderStatus.PAID, false, FROM, TO);

        assertThatThrownBy(() -> tenantOrderQueryService.listOrdersBatch(orderQuery, 1, 1001))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> tenantOrderQueryService.listReverseOrdersBatch(reverseQuery, 0, 100))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void listOrderItemsAppliesFiltersAndMapsRowView() {
        when(orderItemMapper.selectItemRows(any(Page.class), any(OrderItemRowQuery.class)))
                .thenAnswer(invocation -> {
                    Page<OrderItemRowEntity> pageArg = invocation.getArgument(0);
                    pageArg.setTotal(1L);
                    return List.of(itemRowEntity(3001L, ORDER_ID));
                });
        when(orderItemMapper.selectItemCount(any(OrderItemRowQuery.class))).thenReturn(1L);

        TenantOrderItemListQuery query = new TenantOrderItemListQuery("ORD", "EXT", MY_DISTRIBUTOR_ID,
                OrderStatus.PAID, false, "SKU-3001", "CAT-1", FROM, TO,
                "paidAt", "paidAmount", "ASC", 2, 10);
        PageResult<OrderItemRowView> page = tenantOrderQueryService.listOrderItems(query);

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        OrderItemRowView view = page.items().get(0);
        assertThat(view.itemId()).isEqualTo(3001L);
        assertThat(view.orderId()).isEqualTo(ORDER_ID);
        assertThat(view.externalItemId()).isEqualTo("EXT-ITEM-3001");
        assertThat(view.externalSkuId()).isEqualTo("SKU-3001");
        assertThat(view.externalCategoryId()).isEqualTo("CAT-1");
        assertThat(view.skuName()).isEqualTo("SKU-A");
        assertThat(view.quantity()).isEqualTo(2);
        assertThat(view.paidAmount()).isEqualTo(5000L);
        assertThat(view.commissionableAmount()).isEqualTo(4000L);
        assertThat(view.refundedQuantity()).isZero();
        assertThat(view.refundedAmount()).isZero();
        assertThat(view.orderNo()).isEqualTo("ORD-" + ORDER_ID);
        assertThat(view.externalOrderNo()).isEqualTo("EXT-" + ORDER_ID);
        assertThat(view.channelCode()).isEqualTo("MALL");
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(view.paidAt()).isEqualTo(NOW.minusDays(1));
        assertThat(view.shippedAt()).isEqualTo(NOW.minusHours(12));
        assertThat(view.receivedAt()).isEqualTo(NOW.minusHours(6));
        assertThat(view.settledAt()).isEqualTo(NOW.minusHours(1));
        assertThat(view.closedAt()).isEqualTo(NOW);
        assertThat(view.orderCreatedAt()).isEqualTo(NOW);

        ArgumentCaptor<OrderItemRowQuery> rowQueryCaptor = ArgumentCaptor.forClass(OrderItemRowQuery.class);
        verify(orderItemMapper).selectItemRows(any(Page.class), rowQueryCaptor.capture());
        OrderItemRowQuery rowQuery = rowQueryCaptor.getValue();
        assertThat(rowQuery.tenantId()).isEqualTo(TENANT_ID);
        assertThat(rowQuery.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(rowQuery.orderNo()).isEqualTo("ORD");
        assertThat(rowQuery.externalOrderNo()).isEqualTo("EXT");
        assertThat(rowQuery.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(rowQuery.settlementHold()).isFalse();
        assertThat(rowQuery.externalSkuId()).isEqualTo("SKU-3001");
        assertThat(rowQuery.externalCategoryId()).isEqualTo("CAT-1");
        assertThat(rowQuery.timeField()).isEqualTo("paidAt");
        assertThat(rowQuery.from()).isEqualTo(FROM);
        assertThat(rowQuery.to()).isEqualTo(TO);
        assertThat(rowQuery.sortBy()).isEqualTo("paidAmount");
        assertThat(rowQuery.asc()).isTrue();

        assertThat(tenantOrderQueryService.countOrderItems(query)).isEqualTo(1L);
        assertThat(tenantOrderQueryService.listOrderItemsBatch(query, 1, 1000)).hasSize(1);
    }

    @Test
    void listOrderItemsRejectsInvalidTimeFieldSortByAndBatchSize() {
        assertThatThrownBy(() -> tenantOrderQueryService.listOrderItems(new TenantOrderItemListQuery(
                null, null, null, null, null, null, null, null, null, "updatedAt", null, null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> tenantOrderQueryService.listOrderItems(new TenantOrderItemListQuery(
                null, null, null, null, null, null, null, null, null, null, "totalPaidAmount", null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> tenantOrderQueryService.listOrderItemsBatch(
                new TenantOrderItemListQuery(null, null, null, null, null, null, null,
                        null, null, null, null, null, 1, 20), 1, 1001))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(orderItemMapper);
    }

    @Test
    void listMyOrderItemsBindsDistributorAndSupportsCountAndBatch() {
        when(orderItemMapper.selectItemRows(any(Page.class), any(OrderItemRowQuery.class)))
                .thenAnswer(invocation -> {
                    Page<OrderItemRowEntity> pageArg = invocation.getArgument(0);
                    pageArg.setTotal(1L);
                    return List.of(itemRowEntity(3001L, ORDER_ID));
                });
        when(orderItemMapper.selectItemCount(any(OrderItemRowQuery.class))).thenReturn(1L);

        DistributorOrderItemListQuery query = new DistributorOrderItemListQuery(OrderStatus.SETTLED,
                "SKU-3001", null, FROM, TO, "settledAt", "commissionableAmount", "DESC", 1, 20);
        PageResult<OrderItemRowView> page = distributorOrderQueryService.listMyOrderItems(MY_DISTRIBUTOR_ID, query);
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(distributorOrderQueryService.countMyOrderItems(MY_DISTRIBUTOR_ID, query)).isEqualTo(1L);
        assertThat(distributorOrderQueryService.listMyOrderItemsBatch(MY_DISTRIBUTOR_ID, query, 1, 1000))
                .hasSize(1);

        ArgumentCaptor<OrderItemRowQuery> rowQueryCaptor = ArgumentCaptor.forClass(OrderItemRowQuery.class);
        verify(orderItemMapper, times(2)).selectItemRows(any(Page.class), rowQueryCaptor.capture());
        OrderItemRowQuery rowQuery = rowQueryCaptor.getAllValues().get(0);
        assertThat(rowQuery.tenantId()).isEqualTo(TENANT_ID);
        assertThat(rowQuery.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(rowQuery.orderNo()).isNull();
        assertThat(rowQuery.externalOrderNo()).isNull();
        assertThat(rowQuery.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(rowQuery.settlementHold()).isNull();
        assertThat(rowQuery.externalSkuId()).isEqualTo("SKU-3001");
        assertThat(rowQuery.externalCategoryId()).isNull();
        assertThat(rowQuery.timeField()).isEqualTo("settledAt");
        assertThat(rowQuery.sortBy()).isEqualTo("commissionableAmount");
        assertThat(rowQuery.asc()).isFalse();

        assertThatThrownBy(() -> distributorOrderQueryService.listMyOrderItems(MY_DISTRIBUTOR_ID,
                new DistributorOrderItemListQuery(null, null, null, null, null, null, "totalPaidAmount",
                        null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    private static OrderItemRowEntity itemRowEntity(long itemId, long orderId) {
        OrderItemRowEntity entity = new OrderItemRowEntity();
        entity.setItemId(itemId);
        entity.setOrderId(orderId);
        entity.setExternalItemId("EXT-ITEM-" + itemId);
        entity.setExternalSkuId("SKU-" + itemId);
        entity.setExternalCategoryId("CAT-1");
        entity.setSkuName("SKU-A");
        entity.setQuantity(2);
        entity.setPaidAmount(5000L);
        entity.setCommissionableAmount(4000L);
        entity.setRefundedQuantity(0);
        entity.setRefundedAmount(0L);
        entity.setOrderNo("ORD-" + orderId);
        entity.setExternalOrderNo("EXT-" + orderId);
        entity.setChannelCode("MALL");
        entity.setDistributorId(MY_DISTRIBUTOR_ID);
        entity.setOrderStatus(OrderStatus.PAID);
        entity.setPaidAt(NOW.minusDays(1));
        entity.setShippedAt(NOW.minusHours(12));
        entity.setReceivedAt(NOW.minusHours(6));
        entity.setSettledAt(NOW.minusHours(1));
        entity.setClosedAt(NOW);
        entity.setOrderCreatedAt(NOW);
        return entity;
    }

    private static List<String> componentNames(Class<?> type) {
        return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    private static DistributionOrderEntity order(long id, long distributorId, OrderStatus status) {
        DistributionOrderEntity entity = new DistributionOrderEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setOrderNo("ORD-" + id);
        entity.setExternalOrderNo("EXT-" + id);
        entity.setChannelCode("MALL");
        entity.setDistributorId(distributorId);
        entity.setBuyerExternalId("BUYER-" + id);
        entity.setIsSelfPurchase(false);
        entity.setTotalPaidAmount(10000L);
        entity.setFreightAmount(1000L);
        entity.setCommissionableAmount(8000L);
        entity.setRefundedAmount(0L);
        entity.setOrderStatus(status);
        entity.setSettlementHold(false);
        entity.setPaidAt(NOW.minusDays(1));
        entity.setShippedAt(NOW.minusHours(12));
        entity.setReceivedAt(NOW.minusHours(6));
        entity.setExpectedSettleAt(NOW.plusDays(7));
        entity.setSettledAt(NOW.minusHours(1));
        entity.setClosedAt(NOW);
        entity.setCreatedAt(NOW);
        return entity;
    }

    private static OrderItemEntity item(long id, long orderId) {
        OrderItemEntity entity = new OrderItemEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setOrderId(orderId);
        entity.setExternalItemId("EXT-ITEM-" + id);
        entity.setExternalSkuId("SKU-" + id);
        entity.setExternalCategoryId("CAT-1");
        entity.setSkuName("SKU-A");
        entity.setQuantity(2);
        entity.setPaidAmount(5000L);
        entity.setCommissionableAmount(4000L);
        entity.setRefundedQuantity(0);
        entity.setRefundedAmount(0L);
        entity.setCreatedAt(NOW);
        return entity;
    }

    private static ReverseOrderEntity reverse(long id, long orderId, ReverseOrderStatus status) {
        ReverseOrderEntity entity = new ReverseOrderEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setReverseNo("REV-" + id);
        entity.setExternalReverseNo("EXT-REV-" + id);
        entity.setOrderId(orderId);
        entity.setReverseType(ReverseType.RETURN_REFUND);
        entity.setStatus(status);
        entity.setRefundAmount(500L);
        entity.setHasItemDetail(true);
        entity.setAppliedAt(NOW.minusDays(1));
        entity.setRefundedAt(NOW);
        entity.setClosedAt(NOW.plusHours(1));
        entity.setCreatedAt(NOW);
        return entity;
    }

    private static AttributionSnapshotEntity snapshot(long orderId) {
        AttributionSnapshotEntity entity = new AttributionSnapshotEntity();
        entity.setId(4001L);
        entity.setTenantId(TENANT_ID);
        entity.setOrderId(orderId);
        entity.setDirectDistributorId(MY_DISTRIBUTOR_ID);
        entity.setSelfPurchaseEnabled(true);
        entity.setRuleVersion(null);
        entity.setCreatedAt(NOW);
        return entity;
    }
}
