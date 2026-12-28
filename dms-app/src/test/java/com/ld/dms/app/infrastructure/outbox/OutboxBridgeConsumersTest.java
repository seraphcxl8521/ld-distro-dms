package com.ld.dms.app.infrastructure.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ld.dms.commission.api.CommissionOutboxEvents;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionCalculatedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionLedgerItem;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionReversedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionSettledPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.ReversalLedgerItem;
import com.ld.dms.commission.application.event.OrderCreatedCommissionHandler;
import com.ld.dms.commission.application.event.OrderCreatedEventInput;
import com.ld.dms.commission.application.event.OrderSettledCommissionHandler;
import com.ld.dms.commission.application.event.OrderSettledEventInput;
import com.ld.dms.commission.application.event.ReverseOrderCommissionHandler;
import com.ld.dms.commission.application.event.ReverseOrderRefundedEventInput;
import com.ld.dms.distributor.api.DistributorUpgradeFacade;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.api.OrderOutboxEvents.AttributionNodePayload;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderCreatedPayload;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderSettledPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ItemAllocationPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ItemPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ReverseOrderRefundedPayload;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.settlement.application.ledger.SettlementLedgerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OutboxBridgeConsumersTest {

    private static final long TENANT_ID = 42L;
    private static final LocalDateTime TS = LocalDateTime.of(2026, 12, 28, 10, 30, 0);

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private OrderCreatedCommissionHandler orderCreatedHandler;
    private OrderSettledCommissionHandler orderSettledHandler;
    private ReverseOrderCommissionHandler reverseOrderHandler;
    private DistributorUpgradeFacade distributorUpgradeFacade;
    private SettlementLedgerService settlementLedgerService;

    private OrderToCommissionOutboxConsumer orderToCommission;
    private OrderSettledToDistributorUpgradeOutboxConsumer settledToUpgrade;
    private CommissionToSettlementOutboxConsumer commissionToSettlement;

    @BeforeEach
    void setUp() {
        orderCreatedHandler = mock(OrderCreatedCommissionHandler.class);
        orderSettledHandler = mock(OrderSettledCommissionHandler.class);
        reverseOrderHandler = mock(ReverseOrderCommissionHandler.class);
        distributorUpgradeFacade = mock(DistributorUpgradeFacade.class);
        settlementLedgerService = mock(SettlementLedgerService.class);

        orderToCommission = new OrderToCommissionOutboxConsumer(
                objectMapper, orderCreatedHandler, orderSettledHandler, reverseOrderHandler);
        settledToUpgrade = new OrderSettledToDistributorUpgradeOutboxConsumer(objectMapper, distributorUpgradeFacade);
        commissionToSettlement = new CommissionToSettlementOutboxConsumer(objectMapper, settlementLedgerService);
    }

    @Test
    void supportsAndOrderMatchContract() {
        assertThat(orderToCommission.order()).isEqualTo(10);
        assertThat(orderToCommission.supports(OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED)).isTrue();
        assertThat(orderToCommission.supports(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED)).isTrue();
        assertThat(orderToCommission.supports(OrderOutboxEvents.REVERSE_ORDER_REFUNDED)).isTrue();
        assertThat(orderToCommission.supports(CommissionOutboxEvents.COMMISSION_CALCULATED)).isFalse();
        assertThat(orderToCommission.supports(null)).isFalse();

        assertThat(settledToUpgrade.order()).isEqualTo(20);
        assertThat(settledToUpgrade.supports(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED)).isTrue();
        assertThat(settledToUpgrade.supports(OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED)).isFalse();
        assertThat(settledToUpgrade.supports(OrderOutboxEvents.REVERSE_ORDER_REFUNDED)).isFalse();

        assertThat(commissionToSettlement.order()).isEqualTo(30);
        assertThat(commissionToSettlement.supports(CommissionOutboxEvents.COMMISSION_CALCULATED)).isTrue();
        assertThat(commissionToSettlement.supports(CommissionOutboxEvents.COMMISSION_SETTLED)).isTrue();
        assertThat(commissionToSettlement.supports(CommissionOutboxEvents.COMMISSION_REVERSED)).isTrue();
        assertThat(commissionToSettlement.supports(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED)).isFalse();
    }

    @Test
    void orderCreatedEventMapsAllFieldsToCommissionInput() throws Exception {
        DistributionOrderCreatedPayload payload = new DistributionOrderCreatedPayload(
                TENANT_ID, 1001L, "ORD-1001", "EXT-1", "MALL", 501L,
                true, true, 10000L, 500L, 8500L,
                List.of(
                        new ItemPayload(2001L, "EXT-ITEM-1", "SKU-1", "CAT-1", "商品1", 2, 6000L, 5000L),
                        new ItemPayload(2002L, "EXT-ITEM-2", "SKU-2", null, "商品2", 1, 3500L, 3500L)),
                List.of(
                        new AttributionNodePayload(501L, 0, 1L, 2, "ACTIVE"),
                        new AttributionNodePayload(500L, 1, 2L, 3, "FROZEN")),
                TS);

        orderToCommission.consume(event(1L, OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED, payload));

        ArgumentCaptor<OrderCreatedEventInput> captor = ArgumentCaptor.forClass(OrderCreatedEventInput.class);
        verify(orderCreatedHandler).handle(captor.capture());
        OrderCreatedEventInput input = captor.getValue();
        assertThat(input.tenantId()).isEqualTo(TENANT_ID);
        assertThat(input.orderId()).isEqualTo(1001L);
        assertThat(input.orderNo()).isEqualTo("ORD-1001");
        assertThat(input.isSelfPurchase()).isTrue();
        assertThat(input.selfPurchaseEnabled()).isTrue();
        assertThat(input.items()).containsExactly(
                new OrderCreatedEventInput.OrderItemInput(2001L, "SKU-1", "CAT-1", 2, 5000L),
                new OrderCreatedEventInput.OrderItemInput(2002L, "SKU-2", null, 1, 3500L));
        assertThat(input.attributionChain()).containsExactly(
                new OrderCreatedEventInput.AttributionNodeInput(501L, 2),
                new OrderCreatedEventInput.AttributionNodeInput(500L, 3));
        verifyNoInteractions(orderSettledHandler, reverseOrderHandler);
    }

    @Test
    void orderSettledEventMapsToCommissionSettledInput() throws Exception {
        DistributionOrderSettledPayload payload = new DistributionOrderSettledPayload(
                TENANT_ID, 1002L, "ORD-1002", 501L, 10000L, 2000L, 8000L, TS);

        orderToCommission.consume(event(2L, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED, payload));

        ArgumentCaptor<OrderSettledEventInput> captor = ArgumentCaptor.forClass(OrderSettledEventInput.class);
        verify(orderSettledHandler).handle(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new OrderSettledEventInput(TENANT_ID, 1002L, "ORD-1002", TS));
        verifyNoInteractions(orderCreatedHandler, reverseOrderHandler);
    }

    @Test
    void reverseOrderRefundedEventMapsToReverseCommissionInput() throws Exception {
        ReverseOrderRefundedPayload payload = new ReverseOrderRefundedPayload(
                TENANT_ID, 3001L, "REV-3001", "EXT-REV-1", 1003L, "ORD-1003", ReverseType.RETURN_REFUND,
                2500L, true, true,
                List.of(
                        new ItemAllocationPayload(2001L, 1500L, 1, 1500L, 5000L),
                        new ItemAllocationPayload(2002L, 1000L, 1, 1000L, 3500L)),
                TS);

        orderToCommission.consume(event(3L, OrderOutboxEvents.REVERSE_ORDER_REFUNDED, payload));

        ArgumentCaptor<ReverseOrderRefundedEventInput> captor =
                ArgumentCaptor.forClass(ReverseOrderRefundedEventInput.class);
        verify(reverseOrderHandler).handle(captor.capture());
        ReverseOrderRefundedEventInput input = captor.getValue();
        assertThat(input.tenantId()).isEqualTo(TENANT_ID);
        assertThat(input.reverseOrderId()).isEqualTo(3001L);
        assertThat(input.reverseNo()).isEqualTo("REV-3001");
        assertThat(input.orderId()).isEqualTo(1003L);
        assertThat(input.refundAmount()).isEqualTo(2500L);
        assertThat(input.hasItemDetail()).isTrue();
        assertThat(input.refundedAt()).isEqualTo(TS);
        assertThat(input.itemAllocations()).containsExactly(
                new ReverseOrderRefundedEventInput.ItemAllocationInput(2001L, 1500L, 1500L, 5000L),
                new ReverseOrderRefundedEventInput.ItemAllocationInput(2002L, 1000L, 1000L, 3500L));
        verifyNoInteractions(orderCreatedHandler, orderSettledHandler);
    }

    @Test
    void orderSettledEventRoutesToDistributorUpgradeWithNetSettledAmount() throws Exception {
        DistributionOrderSettledPayload payload = new DistributionOrderSettledPayload(
                TENANT_ID, 1002L, "ORD-1002", 501L, 10000L, 2000L, 8000L, TS);

        settledToUpgrade.consume(event(4L, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED, payload));

        verify(distributorUpgradeFacade).onOrderSettled(TENANT_ID, 1002L, 501L, 8000L);
    }

    @Test
    void commissionCalculatedEventFreezesEachItemWithBizKey() throws Exception {
        CommissionCalculatedPayload payload = new CommissionCalculatedPayload(
                TENANT_ID, 1001L, "ORD-1001",
                List.of(
                        new CommissionLedgerItem(7001L, 501L, 500L),
                        new CommissionLedgerItem(7002L, 500L, 200L)),
                TS);

        commissionToSettlement.consume(event(5L, CommissionOutboxEvents.COMMISSION_CALCULATED, payload));

        verify(settlementLedgerService).freezeCommission(TENANT_ID, 501L, "COMM_CALC:7001", "ORD-1001", 500L);
        verify(settlementLedgerService).freezeCommission(TENANT_ID, 500L, "COMM_CALC:7002", "ORD-1001", 200L);
    }

    @Test
    void commissionSettledEventSettlesEachItemWithBizKey() throws Exception {
        CommissionSettledPayload payload = new CommissionSettledPayload(
                TENANT_ID, 1002L, "ORD-1002",
                List.of(
                        new CommissionLedgerItem(7001L, 501L, 450L),
                        new CommissionLedgerItem(7002L, 500L, 180L)),
                TS);

        commissionToSettlement.consume(event(6L, CommissionOutboxEvents.COMMISSION_SETTLED, payload));

        verify(settlementLedgerService).settleCommission(TENANT_ID, 501L, "COMM_SETTLE:7001", "ORD-1002", 450L);
        verify(settlementLedgerService).settleCommission(TENANT_ID, 500L, "COMM_SETTLE:7002", "ORD-1002", 180L);
    }

    @Test
    void commissionReversedEventRoutesFrozenAndSettledBranches() throws Exception {
        CommissionReversedPayload payload = new CommissionReversedPayload(
                TENANT_ID, 3001L, "REV-3001", 1003L,
                List.of(
                        new ReversalLedgerItem(9001L, 7001L, 501L, 300L, "FROZEN"),
                        new ReversalLedgerItem(9002L, 7002L, 500L, 120L, "SETTLED")),
                TS);

        commissionToSettlement.consume(event(7L, CommissionOutboxEvents.COMMISSION_REVERSED, payload));

        verify(settlementLedgerService).reverseFrozenCommission(
                TENANT_ID, 501L, "COMM_REV:9001", "REV-3001", 300L);
        verify(settlementLedgerService).reverseSettledCommission(
                TENANT_ID, 500L, "COMM_REV:9002", "REV-3001", 120L);
        verify(settlementLedgerService, org.mockito.Mockito.never()).settleCommission(
                anyLong(), anyLong(), anyString(), anyString(), anyLong());
        verify(settlementLedgerService, org.mockito.Mockito.never()).freezeCommission(
                anyLong(), anyLong(), anyString(), anyString(), anyLong());
    }

    @Test
    void commissionReversedEventRejectsUnknownSourceStatus() throws Exception {
        CommissionReversedPayload payload = new CommissionReversedPayload(
                TENANT_ID, 3002L, "REV-3002", 1004L,
                List.of(new ReversalLedgerItem(9003L, 7003L, 501L, 100L, "UNKNOWN")),
                TS);

        assertThatThrownBy(() -> commissionToSettlement.consume(
                event(8L, CommissionOutboxEvents.COMMISSION_REVERSED, payload)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("UNKNOWN")
                .hasMessageContaining("9003");
        verifyNoInteractions(settlementLedgerService);
    }

    @Test
    void handlerExceptionPropagatesForDispatcherRetry() throws Exception {
        DistributionOrderSettledPayload payload = new DistributionOrderSettledPayload(
                TENANT_ID, 1002L, "ORD-1002", 501L, 10000L, 2000L, 8000L, TS);
        doThrow(new IllegalStateException("downstream unavailable"))
                .when(distributorUpgradeFacade).onOrderSettled(anyLong(), anyLong(), anyLong(), anyLong());

        assertThatThrownBy(() -> settledToUpgrade.consume(
                event(9L, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED, payload)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("downstream unavailable");

        doThrow(new IllegalStateException("order created down"))
                .when(orderCreatedHandler).handle(any(OrderCreatedEventInput.class));
        DistributionOrderCreatedPayload created = new DistributionOrderCreatedPayload(
                TENANT_ID, 1001L, "ORD-1001", "EXT-1", "MALL", 501L,
                false, false, 1000L, 0L, 1000L, List.of(), List.of(), TS);
        assertThatThrownBy(() -> orderToCommission.consume(
                event(10L, OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED, created)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("order created down");

        doThrow(new IllegalStateException("ledger down"))
                .when(settlementLedgerService).freezeCommission(anyLong(), anyLong(), anyString(), anyString(), anyLong());
        CommissionCalculatedPayload calculated = new CommissionCalculatedPayload(
                TENANT_ID, 1001L, "ORD-1001", List.of(new CommissionLedgerItem(7001L, 501L, 500L)), TS);
        assertThatThrownBy(() -> commissionToSettlement.consume(
                event(11L, CommissionOutboxEvents.COMMISSION_CALCULATED, calculated)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("ledger down");
    }

    @Test
    void malformedPayloadFailsWithContextInsteadOfSilentlySkipping() {
        OutboxEventEntity malformed = new OutboxEventEntity();
        malformed.setId(12L);
        malformed.setTenantId(TENANT_ID);
        malformed.setEventType(OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        malformed.setPayloadJson("{not-json");

        assertThatThrownBy(() -> settledToUpgrade.consume(malformed))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DistributionOrderSettledPayload");
        verifyNoInteractions(distributorUpgradeFacade);
    }

    @Test
    void unsupportedEventTypeFailsFast() {
        OutboxEventEntity event = new OutboxEventEntity();
        event.setId(13L);
        event.setTenantId(TENANT_ID);
        event.setEventType("UnknownEvent");
        event.setPayloadJson("{}");

        assertThatThrownBy(() -> orderToCommission.consume(event))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("UnknownEvent");
        assertThatThrownBy(() -> commissionToSettlement.consume(event))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("UnknownEvent");
        verifyNoInteractions(orderCreatedHandler, orderSettledHandler, reverseOrderHandler, settlementLedgerService);
    }

    private OutboxEventEntity event(long id, String eventType, Object payload) throws Exception {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setEventType(eventType);
        entity.setPayloadJson(objectMapper.writeValueAsString(payload));
        entity.setStatus("NEW");
        entity.setRetryCount(0);
        return entity;
    }
}
