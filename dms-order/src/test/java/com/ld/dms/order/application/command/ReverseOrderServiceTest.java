package com.ld.dms.order.application.command;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.api.OrderCommandFacade.ApplyReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CloseReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.RefundReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ReverseItemInput;
import com.ld.dms.order.api.OrderCommandFacade.ReverseOrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.application.facade.OrderCommandFacadeImpl;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReverseOrderServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final long REVERSE_ID = 9001L;
    private static final String CHANNEL = "MALL";
    private static final String EXT_ORDER_NO = "EXT-1001";
    private static final String ORDER_NO = "ORD-1001";
    private static final String EXT_REVERSE_NO = "REV-EXT-1";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);

    private DistributionOrderMapper distributionOrderMapper;
    private OrderItemMapper orderItemMapper;
    private ReverseOrderMapper reverseOrderMapper;
    private OutboxEventPublisher outboxEventPublisher;
    private ObjectMapper objectMapper;
    private ReverseOrderService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        distributionOrderMapper = mock(DistributionOrderMapper.class);
        orderItemMapper = mock(OrderItemMapper.class);
        reverseOrderMapper = mock(ReverseOrderMapper.class);
        outboxEventPublisher = mock(OutboxEventPublisher.class);
        ObjectProvider<OutboxEventPublisher> provider = providerOf(outboxEventPublisher);
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        OrderOutboxSupport outboxSupport = new OrderOutboxSupport(provider, objectMapper);
        Clock clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        service = new ReverseOrderService(distributionOrderMapper, orderItemMapper, reverseOrderMapper,
                outboxSupport, objectMapper, clock);
        TenantContext.setTenantId(TENANT_ID);
        doAnswer(invocation -> {
            ReverseOrderEntity entity = invocation.getArgument(0);
            entity.setId(REVERSE_ID);
            return 1;
        }).when(reverseOrderMapper).insert(any(ReverseOrderEntity.class));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private <T> ObjectProvider<T> providerOf(T bean) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(Object... args) {
                return bean;
            }

            @Override
            public T getIfAvailable() {
                return bean;
            }

            @Override
            public T getIfUnique() {
                return bean;
            }

            @Override
            public T getObject() {
                return bean;
            }
        };
    }

    private DistributionOrderEntity order(OrderStatus status, long commissionableAmount) {
        DistributionOrderEntity order = new DistributionOrderEntity();
        order.setId(ORDER_ID);
        order.setTenantId(TENANT_ID);
        order.setOrderNo(ORDER_NO);
        order.setExternalOrderNo(EXT_ORDER_NO);
        order.setChannelCode(CHANNEL);
        order.setDistributorId(55L);
        order.setTotalPaidAmount(commissionableAmount);
        order.setCommissionableAmount(commissionableAmount);
        order.setRefundedAmount(0L);
        order.setOrderStatus(status);
        order.setSettlementHold(false);
        return order;
    }

    private OrderItemEntity item(long id, String externalItemId, int quantity, long commissionableAmount) {
        OrderItemEntity item = new OrderItemEntity();
        item.setId(id);
        item.setTenantId(TENANT_ID);
        item.setOrderId(ORDER_ID);
        item.setExternalItemId(externalItemId);
        item.setExternalSkuId("SKU-" + id);
        item.setSkuName("SKU-" + id);
        item.setQuantity(quantity);
        item.setPaidAmount(commissionableAmount);
        item.setCommissionableAmount(commissionableAmount);
        item.setRefundedQuantity(0);
        item.setRefundedAmount(0L);
        return item;
    }

    private ReverseOrderEntity reverse(long orderId, ReverseOrderStatus status, ReverseType type) {
        ReverseOrderEntity reverse = new ReverseOrderEntity();
        reverse.setId(REVERSE_ID);
        reverse.setTenantId(TENANT_ID);
        reverse.setReverseNo("REV-1");
        reverse.setExternalReverseNo(EXT_REVERSE_NO);
        reverse.setOrderId(orderId);
        reverse.setReverseType(type);
        reverse.setStatus(status);
        reverse.setRefundAmount(0L);
        reverse.setHasItemDetail(false);
        return reverse;
    }

    private void stubOrder(DistributionOrderEntity order) {
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
    }

    private void stubInsertAssignsId() {
        doAnswer(invocation -> {
            DistributionOrderEntity entity = invocation.getArgument(0);
            entity.setId(ORDER_ID);
            return 1;
        }).when(distributionOrderMapper).insert(any(DistributionOrderEntity.class));
        doAnswer(invocation -> {
            OrderItemEntity entity = invocation.getArgument(0);
            entity.setId(2001L);
            return 1;
        }).when(orderItemMapper).insert(any(OrderItemEntity.class));
    }

    // ---------- applyReverseOrder ----------

    @Test
    void applySetsSettlementHoldOnUnsettledOrder() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

        ReverseOrderCommandResult result = service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null));

        assertThat(result.status()).isEqualTo(ReverseOrderStatus.PROCESSING);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(result.reverseOrderId()).isEqualTo(REVERSE_ID);
        assertThat(result.reverseNo()).startsWith("REV");
        assertThat(result.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getSettlementHold()).isTrue();

        ArgumentCaptor<ReverseOrderEntity> captor = ArgumentCaptor.forClass(ReverseOrderEntity.class);
        verify(reverseOrderMapper).insert(captor.capture());
        ReverseOrderEntity saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(ReverseOrderStatus.PROCESSING);
        assertThat(saved.getRefundAmount()).isEqualTo(2000L);
        assertThat(saved.getHasItemDetail()).isFalse();
        assertThat(saved.getAppliedAt()).isEqualTo(NOW);
        assertThat(saved.getClosedAt()).isNull();
        verify(distributionOrderMapper).updateById(order);
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void applyPersistsProvidedAppliedAt() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);
        LocalDateTime customAppliedAt = LocalDateTime.of(2026, 12, 15, 14, 0, 0);

        service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null, customAppliedAt));

        ArgumentCaptor<ReverseOrderEntity> captor = ArgumentCaptor.forClass(ReverseOrderEntity.class);
        verify(reverseOrderMapper).insert(captor.capture());
        assertThat(captor.getValue().getAppliedAt()).isEqualTo(customAppliedAt);
    }

    @Test
    void applyWithItemDetailValidatesAndDoesNotMutateItemRefundedAmount() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 3, 6000L);
        OrderItemEntity item2 = item(2002L, "ITEM-2", 2, 2000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1, item2));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

        ReverseOrderCommandResult result = service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.RETURN_REFUND, 1500L,
                List.of(new ReverseItemInput("ITEM-1", null, 1500L, 1))));

        assertThat(result.status()).isEqualTo(ReverseOrderStatus.PROCESSING);
        assertThat(item1.getRefundedAmount()).isEqualTo(0L);
        assertThat(item1.getRefundedQuantity()).isEqualTo(0);
        verify(orderItemMapper, never()).updateById(any(OrderItemEntity.class));

        ArgumentCaptor<ReverseOrderEntity> captor = ArgumentCaptor.forClass(ReverseOrderEntity.class);
        verify(reverseOrderMapper).insert(captor.capture());
        assertThat(captor.getValue().getHasItemDetail()).isTrue();
        assertThat(captor.getValue().getItemsJson()).contains("\"orderItemId\":2001");
        assertThat(captor.getValue().getItemsJson()).contains("\"refundQuantity\":1");
    }

    @Test
    void applyIdempotentReplayForSameProcessingReverse() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);

        ReverseOrderCommandResult result = service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null));

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.reverseOrderId()).isEqualTo(REVERSE_ID);
        assertThat(result.status()).isEqualTo(ReverseOrderStatus.PROCESSING);
        verify(reverseOrderMapper, never()).insert(any(ReverseOrderEntity.class));
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
    }

    @Test
    void applyRejectsProcessingReverseBoundToOtherOrder() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(reverse(ORDER_ID + 1, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY));

        assertThatThrownBy(() -> service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_STATE_INVALID);
    }

    @Test
    void applyRejectsRegressingTerminalReverseOrders() {
        for (ReverseOrderStatus terminal : List.of(ReverseOrderStatus.REFUNDED, ReverseOrderStatus.CLOSED)) {
            DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
            stubOrder(order);
            when(reverseOrderMapper.selectOne(any(QueryWrapper.class)))
                    .thenReturn(reverse(ORDER_ID, terminal, ReverseType.REFUND_ONLY));

            assertThatThrownBy(() -> service.applyReverseOrder(new ApplyReverseOrderCommand(
                    CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null)))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(e -> {
                        BusinessException be = (BusinessException) e;
                        assertThat(be.getErrorCode()).isEqualTo(ErrorCode.ORDER_STATE_INVALID);
                        assertThat(be.getErrorCode().code()).isEqualTo(42207);
                    });
        }
        verify(reverseOrderMapper, never()).insert(any(ReverseOrderEntity.class));
    }

    @Test
    void applyRejectsInvalidOrExceedingRefundAmount() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 0L, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_AMOUNT_INVALID);

        order.setRefundedAmount(7000L);
        assertThatThrownBy(() -> service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.REVERSE_AMOUNT_EXCEEDED);
    }

    @Test
    void applyWithItemDetailRejectsExceedingItemAmountAndQuantity() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 1000L);
        item1.setRefundedAmount(900L);
        item1.setRefundedQuantity(1);
        OrderItemEntity item2 = item(2002L, "ITEM-2", 3, 7000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1, item2));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.RETURN_REFUND, 500L,
                List.of(new ReverseItemInput("ITEM-1", null, 500L, 0)))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.REVERSE_AMOUNT_EXCEEDED);

        assertThatThrownBy(() -> service.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.RETURN_REFUND, 500L,
                List.of(new ReverseItemInput("ITEM-1", null, 500L, 2)))))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.REVERSE_QUANTITY_EXCEEDED);
    }

    // ---------- refundReverseOrder ----------

    @Test
    void refundSkippingProcessingAllocatesWholeOrderDeterministically() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.PAID, 10000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 6000L);
        OrderItemEntity item2 = item(2002L, "ITEM-2", 1, 4000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1, item2));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        ReverseOrderCommandResult result = service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 3333L, null));

        assertThat(result.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(item1.getRefundedAmount()).isEqualTo(2000L);
        assertThat(item2.getRefundedAmount()).isEqualTo(1333L);
        assertThat(item1.getRefundedQuantity()).isEqualTo(0);
        assertThat(item2.getRefundedQuantity()).isEqualTo(0);
        assertThat(order.getRefundedAmount()).isEqualTo(3333L);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getSettlementHold()).isFalse();

        ArgumentCaptor<ReverseOrderEntity> reverseCaptor = ArgumentCaptor.forClass(ReverseOrderEntity.class);
        verify(reverseOrderMapper).insert(reverseCaptor.capture());
        ReverseOrderEntity saved = reverseCaptor.getValue();
        assertThat(saved.getStatus()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(saved.getRefundAmount()).isEqualTo(3333L);
        assertThat(saved.getHasItemDetail()).isFalse();
        assertThat(saved.getRefundedAt()).isEqualTo(NOW);
        assertThat(saved.getAppliedAt()).isEqualTo(NOW);
        assertThat(saved.getClosedAt()).isNull();
        JsonNode itemsJson = objectMapper.readTree(saved.getItemsJson());
        assertThat(itemsJson).hasSize(2);
        assertThat(itemsJson.get(0).get("orderItemId").asLong()).isEqualTo(2001L);
        assertThat(itemsJson.get(0).get("refundAmount").asLong()).isEqualTo(2000L);
        assertThat(itemsJson.get(0).get("cumRefundedAmount").asLong()).isEqualTo(2000L);
        assertThat(itemsJson.get(0).get("itemCommissionableAmount").asLong()).isEqualTo(6000L);
        assertThat(itemsJson.get(1).get("orderItemId").asLong()).isEqualTo(2002L);
        assertThat(itemsJson.get(1).get("refundAmount").asLong()).isEqualTo(1333L);
        assertThat(itemsJson.get(1).get("cumRefundedAmount").asLong()).isEqualTo(1333L);
        verify(orderItemMapper).updateById(item1);
        verify(orderItemMapper).updateById(item2);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo(OrderOutboxEvents.REVERSE_ORDER_REFUNDED);
        assertThat(event.getAggregateType()).isEqualTo(OrderOutboxEvents.AGGREGATE_TYPE_ORDER);
        assertThat(event.getAggregateId()).isEqualTo(ORDER_ID);
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("reverseOrderId").asLong()).isEqualTo(REVERSE_ID);
        assertThat(payload.get("externalReverseNo").asText()).isEqualTo(EXT_REVERSE_NO);
        assertThat(payload.get("refundAmount").asLong()).isEqualTo(3333L);
        assertThat(payload.get("hasItemDetail").asBoolean()).isFalse();
        assertThat(payload.get("orderWasSettled").asBoolean()).isFalse();
        assertThat(payload.get("itemAllocations")).hasSize(2);
        assertThat(payload.get("refundedAt").asText()).isEqualTo("2026-12-28T10:00:00");
    }

    @Test
    void refundPersistsProvidedRefundedAtAndReplayDoesNotOverwrite() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 10000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 10000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        LocalDateTime customRefundedAt = LocalDateTime.of(2026, 12, 22, 16, 45, 0);

        service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 1000L, null, customRefundedAt));

        ArgumentCaptor<ReverseOrderEntity> captor = ArgumentCaptor.forClass(ReverseOrderEntity.class);
        verify(reverseOrderMapper).insert(captor.capture());
        assertThat(captor.getValue().getRefundedAt()).isEqualTo(customRefundedAt);
        assertThat(captor.getValue().getAppliedAt()).isEqualTo(NOW);
    }

    @Test
    void refundWithItemDetailValidatesAndUpdatesQuantities() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.PAID, 10000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 3, 6000L);
        OrderItemEntity item2 = item(2002L, "ITEM-2", 2, 4000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1, item2));
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.RETURN_REFUND);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        ReverseOrderCommandResult result = service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.RETURN_REFUND, 2000L,
                List.of(new ReverseItemInput("ITEM-1", null, 1500L, 1),
                        new ReverseItemInput(null, 2002L, 500L, 0))));

        assertThat(result.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(item1.getRefundedAmount()).isEqualTo(1500L);
        assertThat(item1.getRefundedQuantity()).isEqualTo(1);
        assertThat(item2.getRefundedAmount()).isEqualTo(500L);
        assertThat(item2.getRefundedQuantity()).isEqualTo(0);
        assertThat(order.getRefundedAmount()).isEqualTo(2000L);

        verify(reverseOrderMapper).updateById(existing);
        verify(reverseOrderMapper, never()).insert(any(ReverseOrderEntity.class));
        assertThat(existing.getStatus()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(existing.getHasItemDetail()).isTrue();
        assertThat(existing.getRefundedAt()).isEqualTo(NOW);
        JsonNode itemsJson = objectMapper.readTree(existing.getItemsJson());
        assertThat(itemsJson).hasSize(2);
        assertThat(itemsJson.get(0).get("refundQuantity").asInt()).isEqualTo(1);
        assertThat(itemsJson.get(1).get("refundAmount").asLong()).isEqualTo(500L);
    }

    @Test
    void refundAfterSettlementKeepsSettledAndMarksOrderWasSettled() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.SETTLED, 8000L);
        order.setSettledAt(NOW.minusDays(1));
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 8000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        ReverseOrderCommandResult result = service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 8000L, null));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getSettledAt()).isEqualTo(NOW.minusDays(1));
        assertThat(order.getRefundedAmount()).isEqualTo(8000L);
        assertThat(item1.getRefundedAmount()).isEqualTo(8000L);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo(OrderOutboxEvents.REVERSE_ORDER_REFUNDED);
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("orderWasSettled").asBoolean()).isTrue();
    }

    @Test
    void refundBeforeSettlementFullAmountClosesOrderWithoutSettledEvent() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        order.setSettlementHold(true);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 8000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        ReverseOrderCommandResult result = service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 8000L, null));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.CLOSED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CLOSED);
        assertThat(order.getSettlementHold()).isFalse();
        assertThat(order.getSettledAt()).isNull();
        assertThat(order.getClosedAt()).isEqualTo(NOW);
        assertThat(order.getRefundedAmount()).isEqualTo(8000L);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo(OrderOutboxEvents.REVERSE_ORDER_REFUNDED);
    }

    @Test
    void refundPartialAfterHoldReleaseImmediatelySettlesWhenDue() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        order.setSettlementHold(true);
        order.setExpectedSettleAt(NOW);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 8000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        ReverseOrderCommandResult result = service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getSettlementHold()).isFalse();
        assertThat(order.getSettledAt()).isEqualTo(NOW);
        assertThat(order.getRefundedAmount()).isEqualTo(2000L);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(2)).publish(eventCaptor.capture());
        List<OutboxEvent> events = eventCaptor.getAllValues();
        assertThat(events.get(0).getEventType()).isEqualTo(OrderOutboxEvents.REVERSE_ORDER_REFUNDED);
        assertThat(events.get(1).getEventType()).isEqualTo(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        JsonNode settledPayload = objectMapper.readTree(events.get(1).getPayloadJson());
        assertThat(settledPayload.get("commissionableAmount").asLong()).isEqualTo(8000L);
        assertThat(settledPayload.get("refundedAmount").asLong()).isEqualTo(2000L);
        assertThat(settledPayload.get("netSettledAmount").asLong()).isEqualTo(6000L);
        assertThat(settledPayload.get("settledAt").asText()).isEqualTo("2026-12-28T10:00:00");
    }

    @Test
    void refundWithOtherProcessingReverseKeepsHold() {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        order.setSettlementHold(true);
        order.setExpectedSettleAt(NOW);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 8000L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);

        ReverseOrderCommandResult result = service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(order.getSettlementHold()).isTrue();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.RECEIVED);
        verify(outboxEventPublisher, times(1)).publish(any());
    }

    @Test
    void refundRejectsProcessingReverseBoundToOtherOrderWithoutMutating() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        ReverseOrderEntity foreign = reverse(ORDER_ID + 1, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        foreign.setRefundAmount(1234L);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(foreign);

        assertThatThrownBy(() -> service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.ORDER_STATE_INVALID);
                    assertThat(be.getErrorCode().code()).isEqualTo(42207);
                });

        assertThat(foreign.getStatus()).isEqualTo(ReverseOrderStatus.PROCESSING);
        assertThat(foreign.getRefundAmount()).isEqualTo(1234L);
        assertThat(foreign.getRefundedAt()).isNull();
        verify(reverseOrderMapper, never()).updateById(any(ReverseOrderEntity.class));
        verify(reverseOrderMapper, never()).insert(any(ReverseOrderEntity.class));
        verify(orderItemMapper, never()).updateById(any(OrderItemEntity.class));
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void refundIdempotentReplayDoesNotPublishOutbox() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.REFUNDED, ReverseType.REFUND_ONLY);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);

        ReverseOrderCommandResult result = service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null));

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        verify(reverseOrderMapper, never()).insert(any(ReverseOrderEntity.class));
        verify(reverseOrderMapper, never()).updateById(any(ReverseOrderEntity.class));
        verify(orderItemMapper, never()).updateById(any(OrderItemEntity.class));
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void refundRejectsClosedReverseOrder() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(reverse(ORDER_ID, ReverseOrderStatus.CLOSED, ReverseType.REFUND_ONLY));

        assertThatThrownBy(() -> service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_STATE_INVALID);
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void refundRejectsExceedingAmountAndQuantity() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        order.setRefundedAmount(7000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 1, 1000L);
        item1.setRefundedAmount(900L);
        item1.setRefundedQuantity(1);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 2000L, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.REVERSE_AMOUNT_EXCEEDED);
                    assertThat(be.getErrorCode().code()).isEqualTo(42208);
                });

        order.setRefundedAmount(0L);
        assertThatThrownBy(() -> service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.REFUND_ONLY, 500L, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.REVERSE_AMOUNT_EXCEEDED);
                    assertThat(be.getErrorCode().code()).isEqualTo(42208);
                });
    }

    @Test
    void refundWithItemDetailRejectsExceedingQuantity() {
        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 8000L);
        item1.setRefundedQuantity(2);
        item1.setRefundedAmount(0L);
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, ReverseType.RETURN_REFUND, 500L,
                List.of(new ReverseItemInput("ITEM-1", null, 500L, 1)))))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.REVERSE_QUANTITY_EXCEEDED);
                    assertThat(be.getErrorCode().code()).isEqualTo(42209);
                });
        verify(orderItemMapper, never()).updateById(any(OrderItemEntity.class));
        verify(reverseOrderMapper, never()).insert(any(ReverseOrderEntity.class));
        verify(outboxEventPublisher, never()).publish(any());
    }

    // ---------- closeReverseOrder ----------

    @Test
    void closeReleasingLastHoldSettlesImmediatelyWhenDue() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        order.setSettlementHold(true);
        order.setExpectedSettleAt(NOW);
        order.setRefundedAmount(2000L);
        stubOrder(order);
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        ReverseOrderCommandResult result = service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO));

        assertThat(result.status()).isEqualTo(ReverseOrderStatus.CLOSED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(result.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(existing.getStatus()).isEqualTo(ReverseOrderStatus.CLOSED);
        assertThat(existing.getClosedAt()).isEqualTo(NOW);
        assertThat(order.getSettlementHold()).isFalse();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getSettledAt()).isEqualTo(NOW);
        verify(reverseOrderMapper).updateById(existing);
        verify(distributionOrderMapper).updateById(order);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("commissionableAmount").asLong()).isEqualTo(8000L);
        assertThat(payload.get("refundedAmount").asLong()).isEqualTo(2000L);
        assertThat(payload.get("netSettledAmount").asLong()).isEqualTo(6000L);
    }

    @Test
    void closePersistsProvidedClosedAtAndReplayKeepsOriginal() {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        order.setSettlementHold(true);
        order.setExpectedSettleAt(NOW.plusSeconds(1));
        stubOrder(order);
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        LocalDateTime customClosedAt = LocalDateTime.of(2026, 12, 25, 11, 30, 0);

        service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, customClosedAt));

        assertThat(existing.getStatus()).isEqualTo(ReverseOrderStatus.CLOSED);
        assertThat(existing.getClosedAt()).isEqualTo(customClosedAt);
        verify(reverseOrderMapper).updateById(existing);

        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
        LocalDateTime laterClosedAt = LocalDateTime.of(2026, 12, 26, 8, 0, 0);
        ReverseOrderCommandResult replay = service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO, laterClosedAt));
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(existing.getClosedAt()).isEqualTo(customClosedAt);
    }

    @Test
    void closeLastHoldNotDueYetOnlyReleasesHold() {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        order.setSettlementHold(true);
        order.setExpectedSettleAt(NOW.plusSeconds(1));
        stubOrder(order);
        ReverseOrderEntity existing = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(existing);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        ReverseOrderCommandResult result = service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(order.getSettlementHold()).isFalse();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.RECEIVED);
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void closeFirstOfTwoProcessingReversesKeepsHoldThenSecondReleases() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        order.setSettlementHold(true);
        order.setExpectedSettleAt(NOW);
        stubOrder(order);
        ReverseOrderEntity first = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        first.setExternalReverseNo("REV-EXT-1");
        ReverseOrderEntity second = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        second.setId(REVERSE_ID + 1);
        second.setExternalReverseNo("REV-EXT-2");

        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(first, second);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L, 0L);

        ReverseOrderCommandResult firstResult = service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, "REV-EXT-1"));
        assertThat(firstResult.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(first.getStatus()).isEqualTo(ReverseOrderStatus.CLOSED);
        assertThat(order.getSettlementHold()).isTrue();
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
        verify(outboxEventPublisher, never()).publish(any());

        ReverseOrderCommandResult secondResult = service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, "REV-EXT-2"));
        assertThat(secondResult.status()).isEqualTo(ReverseOrderStatus.CLOSED);
        assertThat(secondResult.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(second.getStatus()).isEqualTo(ReverseOrderStatus.CLOSED);
        assertThat(order.getSettlementHold()).isFalse();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getSettledAt()).isEqualTo(NOW);
        verify(distributionOrderMapper).updateById(order);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
    }

    @Test
    void closeIdempotentReplayWhenAlreadyClosed() {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        stubOrder(order);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(reverse(ORDER_ID, ReverseOrderStatus.CLOSED, ReverseType.REFUND_ONLY));

        ReverseOrderCommandResult result = service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO));

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.status()).isEqualTo(ReverseOrderStatus.CLOSED);
        verify(reverseOrderMapper, never()).updateById(any(ReverseOrderEntity.class));
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void closeThrowsNotFoundWhenReverseMissingAndStateInvalidWhenRefunded() {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED, 8000L);
        stubOrder(order);
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        when(reverseOrderMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(reverse(ORDER_ID, ReverseOrderStatus.REFUNDED, ReverseType.REFUND_ONLY));
        assertThatThrownBy(() -> service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ORDER_STATE_INVALID);
    }

    @Test
    void closeThrowsNotFoundWhenOrderMissing() {
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(null);

        assertThatThrownBy(() -> service.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, EXT_REVERSE_NO)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(reverseOrderMapper, never()).selectOne(any(QueryWrapper.class));
    }

    // ---------- OrderCommandFacadeImpl ----------

    @Test
    @SuppressWarnings("unchecked")
    void facadeDelegatesAllMethods() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        ObjectProvider<OutboxEventPublisher> provider = providerOf(outboxEventPublisher);
        OrderOutboxSupport outboxSupport = new OrderOutboxSupport(provider, objectMapper);
        OrderCreationService creationService = new OrderCreationService(
                distributionOrderMapper, orderItemMapper, mock(com.ld.dms.order.infrastructure.mapper.AttributionSnapshotMapper.class),
                mock(com.ld.dms.tenant.api.TenantQueryFacade.class),
                mock(com.ld.dms.distributor.api.AttributionSnapshotFacade.class),
                outboxSupport, objectMapper);
        OrderFulfillmentService fulfillmentService = new OrderFulfillmentService(
                distributionOrderMapper, reverseOrderMapper,
                mock(com.ld.dms.tenant.api.TenantQueryFacade.class), provider, objectMapper, clock);
        ReverseOrderService reverseService = new ReverseOrderService(
                distributionOrderMapper, orderItemMapper, reverseOrderMapper,
                outboxSupport, objectMapper, clock);
        OrderCommandFacadeImpl facade = new OrderCommandFacadeImpl(creationService, fulfillmentService, reverseService);

        DistributionOrderEntity order = order(OrderStatus.PAID, 8000L);
        stubOrder(order);
        OrderItemEntity item1 = item(2001L, "ITEM-1", 2, 8000L);
        ReverseOrderEntity processingToClose = reverse(ORDER_ID, ReverseOrderStatus.PROCESSING, ReverseType.REFUND_ONLY);
        processingToClose.setExternalReverseNo("REV-EXT-CLOSE");
        when(orderItemMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(item1));
        when(reverseOrderMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(null, null, processingToClose);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        assertThat(facade.markShipped(
                new com.ld.dms.order.api.OrderCommandFacade.MarkOrderShippedCommand(CHANNEL, EXT_ORDER_NO))
                .orderStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(facade.markReceived(
                new com.ld.dms.order.api.OrderCommandFacade.MarkOrderReceivedCommand(CHANNEL, EXT_ORDER_NO))
                .orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(facade.applyReverseOrder(new ApplyReverseOrderCommand(CHANNEL, EXT_ORDER_NO,
                "REV-EXT-APPLY", ReverseType.REFUND_ONLY, 100L, null)).status())
                .isEqualTo(ReverseOrderStatus.PROCESSING);
        assertThat(facade.refundReverseOrder(new RefundReverseOrderCommand(CHANNEL, EXT_ORDER_NO,
                "REV-EXT-APPLY", ReverseType.REFUND_ONLY, 100L, null)).status())
                .isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(facade.markCompleted(
                new com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand(CHANNEL, EXT_ORDER_NO))
                .orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(facade.closeReverseOrder(new CloseReverseOrderCommand(CHANNEL, EXT_ORDER_NO, "REV-EXT-CLOSE")).status())
                .isEqualTo(ReverseOrderStatus.CLOSED);
        assertThatThrownBy(() -> facade.createPaidOrder(null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }
}
