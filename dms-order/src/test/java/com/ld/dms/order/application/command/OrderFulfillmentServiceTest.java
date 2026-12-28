package com.ld.dms.order.application.command;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderReceivedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderShippedCommand;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.ReverseOrderMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderFulfillmentServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final String CHANNEL = "MALL";
    private static final String EXT_ORDER_NO = "EXT-1001";
    private static final String ORDER_NO = "ORD-1001";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);

    private DistributionOrderMapper distributionOrderMapper;
    private ReverseOrderMapper reverseOrderMapper;
    private TenantQueryFacade tenantQueryFacade;
    private OutboxEventPublisher outboxEventPublisher;
    private ObjectMapper objectMapper;
    private OrderFulfillmentService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        distributionOrderMapper = mock(DistributionOrderMapper.class);
        reverseOrderMapper = mock(ReverseOrderMapper.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        outboxEventPublisher = mock(OutboxEventPublisher.class);
        ObjectProvider<OutboxEventPublisher> provider = providerOf(outboxEventPublisher);
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        Clock clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC);
        service = new OrderFulfillmentService(distributionOrderMapper, reverseOrderMapper,
                tenantQueryFacade, provider, objectMapper, clock);
        TenantContext.setTenantId(TENANT_ID);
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

    private DistributionOrderEntity order(OrderStatus status) {
        DistributionOrderEntity order = new DistributionOrderEntity();
        order.setId(ORDER_ID);
        order.setTenantId(TENANT_ID);
        order.setOrderNo(ORDER_NO);
        order.setExternalOrderNo(EXT_ORDER_NO);
        order.setChannelCode(CHANNEL);
        order.setDistributorId(55L);
        order.setTotalPaidAmount(10000L);
        order.setCommissionableAmount(8000L);
        order.setRefundedAmount(0L);
        order.setOrderStatus(status);
        order.setSettlementHold(false);
        return order;
    }

    @Test
    void markShippedMovesPaidToShipped() {
        DistributionOrderEntity order = order(OrderStatus.PAID);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);

        OrderCommandResult result = service.markShipped(new MarkOrderShippedCommand(CHANNEL, EXT_ORDER_NO));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(order.getShippedAt()).isEqualTo(NOW);
        verify(distributionOrderMapper).updateById(order);
    }

    @Test
    void markShippedPersistsProvidedShippedAt() {
        DistributionOrderEntity order = order(OrderStatus.PAID);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        LocalDateTime customShippedAt = LocalDateTime.of(2026, 12, 20, 9, 15, 0);

        service.markShipped(new MarkOrderShippedCommand(CHANNEL, EXT_ORDER_NO, customShippedAt));

        assertThat(order.getShippedAt()).isEqualTo(customShippedAt);
        verify(distributionOrderMapper).updateById(order);
    }

    @Test
    void markReceivedUsesProvidedReceivedAtForExpectedSettleAt() {
        DistributionOrderEntity order = order(OrderStatus.SHIPPED);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        when(tenantQueryFacade.settlementWindowDays(TENANT_ID)).thenReturn(7);
        LocalDateTime customReceivedAt = LocalDateTime.of(2026, 12, 20, 18, 0, 0);

        OrderCommandResult result = service.markReceived(
                new MarkOrderReceivedCommand(CHANNEL, EXT_ORDER_NO, customReceivedAt));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(order.getReceivedAt()).isEqualTo(customReceivedAt);
        assertThat(order.getExpectedSettleAt()).isEqualTo(customReceivedAt.plusDays(7));
        verify(distributionOrderMapper).updateById(order);
    }

    @Test
    void markShippedThrowsNotFoundWhenOrderMissing() {
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(null);

        assertThatThrownBy(() -> service.markShipped(new MarkOrderShippedCommand(CHANNEL, EXT_ORDER_NO)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void paidToShippedToReceivedFlow() {
        DistributionOrderEntity order = order(OrderStatus.PAID);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        when(tenantQueryFacade.settlementWindowDays(TENANT_ID)).thenReturn(7);

        service.markShipped(new MarkOrderShippedCommand(CHANNEL, EXT_ORDER_NO));
        OrderCommandResult result = service.markReceived(new MarkOrderReceivedCommand(CHANNEL, EXT_ORDER_NO));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(order.getReceivedAt()).isEqualTo(NOW);
        assertThat(order.getExpectedSettleAt()).isEqualTo(NOW.plusDays(7));
        verify(distributionOrderMapper, org.mockito.Mockito.times(2)).updateById(order);
    }

    @Test
    void markReceivedAllowsSkippingShipped() {
        DistributionOrderEntity order = order(OrderStatus.PAID);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        when(tenantQueryFacade.settlementWindowDays(TENANT_ID)).thenReturn(15);

        OrderCommandResult result = service.markReceived(new MarkOrderReceivedCommand(CHANNEL, EXT_ORDER_NO));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(order.getReceivedAt()).isEqualTo(NOW);
        assertThat(order.getExpectedSettleAt()).isEqualTo(NOW.plusDays(15));
    }

    @Test
    void staleShippedAfterReceivedOrSettledIsIgnored() {
        for (OrderStatus status : List.of(OrderStatus.SHIPPED, OrderStatus.RECEIVED,
                OrderStatus.SETTLED, OrderStatus.CLOSED)) {
            DistributionOrderEntity order = order(status);
            when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);

            OrderCommandResult result = service.markShipped(new MarkOrderShippedCommand(CHANNEL, EXT_ORDER_NO));

            assertThat(result.orderStatus()).isEqualTo(status);
            assertThat(result.idempotentReplay()).isTrue();
        }
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
    }

    @Test
    void expectedSettleAtFrozenOnFirstReceived() {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED);
        LocalDateTime firstExpected = NOW.minusDays(3);
        order.setReceivedAt(NOW.minusDays(10));
        order.setExpectedSettleAt(firstExpected);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        when(tenantQueryFacade.settlementWindowDays(TENANT_ID)).thenReturn(30);

        OrderCommandResult result = service.markReceived(new MarkOrderReceivedCommand(CHANNEL, EXT_ORDER_NO));

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(order.getExpectedSettleAt()).isEqualTo(firstExpected);
        verify(tenantQueryFacade, never()).settlementWindowDays(anyLong());
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
    }

    @Test
    void markCompletedSettlesImmediatelyWithNetSettledAmount() throws Exception {
        DistributionOrderEntity order = order(OrderStatus.RECEIVED);
        order.setRefundedAmount(2000L);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        OrderCommandResult result = service.markCompleted(new MarkOrderCompletedCommand(CHANNEL, EXT_ORDER_NO));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(order.getSettledAt()).isEqualTo(NOW);
        assertThat(order.getSettlementHold()).isFalse();
        verify(distributionOrderMapper).updateById(order);

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher).publish(captor.capture());
        OutboxEvent event = captor.getValue();
        assertThat(event.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getAggregateType()).isEqualTo(OrderOutboxEvents.AGGREGATE_TYPE_ORDER);
        assertThat(event.getAggregateId()).isEqualTo(ORDER_ID);
        assertThat(event.getEventType()).isEqualTo(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.NEW);
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("commissionableAmount").asLong()).isEqualTo(8000L);
        assertThat(payload.get("refundedAmount").asLong()).isEqualTo(2000L);
        assertThat(payload.get("netSettledAmount").asLong()).isEqualTo(6000L);
        assertThat(payload.get("settledAt").asText()).isEqualTo("2026-12-28T10:00:00");
    }

    @Test
    void markCompletedFillsProvidedReceivedAtWhenAbsent() {
        DistributionOrderEntity order = order(OrderStatus.PAID);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        LocalDateTime customReceivedAt = LocalDateTime.of(2026, 12, 21, 12, 0, 0);

        service.markCompleted(new MarkOrderCompletedCommand(CHANNEL, EXT_ORDER_NO, customReceivedAt));

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getReceivedAt()).isEqualTo(customReceivedAt);
        assertThat(order.getSettledAt()).isEqualTo(NOW);
    }

    @Test
    void markCompletedHoldsWhenProcessingReverseExists() {
        DistributionOrderEntity order = order(OrderStatus.PAID);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);

        OrderCommandResult result = service.markCompleted(new MarkOrderCompletedCommand(CHANNEL, EXT_ORDER_NO));

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(result.idempotentReplay()).isFalse();
        assertThat(order.getSettlementHold()).isTrue();
        assertThat(order.getExpectedSettleAt()).isEqualTo(NOW);
        assertThat(order.getReceivedAt()).isEqualTo(NOW);
        assertThat(order.getSettledAt()).isNull();
        verify(distributionOrderMapper).updateById(order);
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void markCompletedIsIdempotentForSettledAndClosed() {
        for (OrderStatus status : List.of(OrderStatus.SETTLED, OrderStatus.CLOSED)) {
            DistributionOrderEntity order = order(status);
            when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(order);

            OrderCommandResult result = service.markCompleted(new MarkOrderCompletedCommand(CHANNEL, EXT_ORDER_NO));

            assertThat(result.orderStatus()).isEqualTo(status);
            assertThat(result.idempotentReplay()).isTrue();
        }
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void settleOrderInNewTxBindsAndClearsTenantContextAndSettles() {
        TenantContext.clear();
        DistributionOrderEntity order = order(OrderStatus.RECEIVED);
        order.setExpectedSettleAt(NOW);
        when(distributionOrderMapper.selectByIdForUpdate(ORDER_ID)).thenAnswer(invocation -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            return order;
        });
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        boolean settled = service.settleOrderInNewTx(TENANT_ID, ORDER_ID);

        assertThat(settled).isTrue();
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(order.getSettledAt()).isEqualTo(NOW);
        verify(distributionOrderMapper).updateById(order);
        verify(outboxEventPublisher).publish(any());
    }

    @Test
    void settleOrderInNewTxReturnsFalseForTenantMismatch() {
        TenantContext.clear();
        DistributionOrderEntity order = order(OrderStatus.RECEIVED);
        order.setTenantId(TENANT_ID + 1);
        order.setExpectedSettleAt(NOW);
        when(distributionOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        assertThat(service.settleOrderInNewTx(TENANT_ID, ORDER_ID)).isFalse();
        assertThat(TenantContext.getTenantId()).isNull();
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
    }

    @Test
    void settleOrderInNewTxDoubleChecksStateHoldAndDueTime() {
        TenantContext.clear();
        DistributionOrderEntity hold = order(OrderStatus.RECEIVED);
        hold.setSettlementHold(true);
        hold.setExpectedSettleAt(NOW);
        when(distributionOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(hold);
        assertThat(service.settleOrderInNewTx(TENANT_ID, ORDER_ID)).isFalse();

        DistributionOrderEntity future = order(OrderStatus.RECEIVED);
        future.setExpectedSettleAt(NOW.plusSeconds(1));
        when(distributionOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(future);
        assertThat(service.settleOrderInNewTx(TENANT_ID, ORDER_ID)).isFalse();

        DistributionOrderEntity wrongStatus = order(OrderStatus.SHIPPED);
        wrongStatus.setExpectedSettleAt(NOW);
        when(distributionOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(wrongStatus);
        assertThat(service.settleOrderInNewTx(TENANT_ID, ORDER_ID)).isFalse();

        assertThat(TenantContext.getTenantId()).isNull();
        verify(distributionOrderMapper, never()).updateById(any(DistributionOrderEntity.class));
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void settleOrderInNewTxHoldsWhenProcessingReverseExists() {
        TenantContext.clear();
        DistributionOrderEntity order = order(OrderStatus.RECEIVED);
        order.setExpectedSettleAt(NOW);
        when(distributionOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(reverseOrderMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);

        assertThat(service.settleOrderInNewTx(TENANT_ID, ORDER_ID)).isFalse();
        assertThat(order.getSettlementHold()).isTrue();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(TenantContext.getTenantId()).isNull();
        verify(distributionOrderMapper).updateById(order);
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void settleOrderInNewTxReturnsFalseWhenOrderMissing() {
        when(distributionOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(null);

        assertThat(service.settleOrderInNewTx(TENANT_ID, ORDER_ID)).isFalse();
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void findDueCandidatesDelegatesWithClockNow() {
        DistributionOrderMapper.SettlementCandidate candidate =
                new DistributionOrderMapper.SettlementCandidate(ORDER_ID, TENANT_ID);
        when(distributionOrderMapper.selectDueForSettlement(eq(NOW), eq(200))).thenReturn(List.of(candidate));

        List<DistributionOrderMapper.SettlementCandidate> result = service.findDueCandidates(200);

        assertThat(result).containsExactly(candidate);
    }
}
