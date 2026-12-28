package com.ld.dms.integration.application.open;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.integration.api.OpenCallbackPrincipal;
import com.ld.dms.integration.application.callback.CallbackClaimResult;
import com.ld.dms.integration.application.callback.CallbackLogTransactionService;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.order.api.OrderCommandFacade;
import com.ld.dms.order.api.OrderCommandFacade.ApplyReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CloseReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderReceivedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderShippedCommand;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderCommandFacade.RefundReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ReverseOrderCommandResult;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OpenOrderCallbackServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long CHANNEL_ID = 11L;
    private static final String CHANNEL_CODE = "MALL_A";
    private static final String EVENT_ID = "evt-7001";
    private static final String RAW_JSON =
            "{\"externalOrderNo\":\"SO-1\",\"channelCode\":\"FAKE_CHANNEL\",\"mobile\":\"13800000000\"}";
    private static final String SANITIZED_JSON =
            "{\"externalOrderNo\":\"SO-1\",\"channelCode\":\"FAKE_CHANNEL\",\"mobile\":\"***\"}";
    private static final long LOG_ID = 9001L;
    private static final java.time.LocalDateTime PAID_AT = java.time.LocalDateTime.of(2026, 12, 20, 9, 30, 0);

    private OpenCallbackPrincipal principal;
    private CallbackPayloadSanitizer payloadSanitizer;
    private CallbackLogTransactionService callbackLogTransactionService;
    private OrderCommandFacade orderCommandFacade;
    private ObjectMapper objectMapper;
    private OpenOrderCallbackService service;

    @BeforeEach
    void setUp() {
        principal = new OpenCallbackPrincipal(TENANT_ID, CHANNEL_ID, CHANNEL_CODE, "ak_test",
                EVENT_ID, "nonce-1", 1_800_000_000L);
        payloadSanitizer = mock(CallbackPayloadSanitizer.class);
        callbackLogTransactionService = mock(CallbackLogTransactionService.class);
        orderCommandFacade = mock(OrderCommandFacade.class);
        objectMapper = new ObjectMapper();
        service = new OpenOrderCallbackService(
                payloadSanitizer, callbackLogTransactionService, orderCommandFacade, objectMapper);
        when(payloadSanitizer.sanitizeJson(RAW_JSON)).thenReturn(SANITIZED_JSON);
    }

    @Test
    void handleOrderPaidRoutesToCreatePaidOrderWithPrincipalChannelCode() throws Exception {
        givenProceed(CallbackEventType.ORDER_PAID);
        when(orderCommandFacade.createPaidOrder(any()))
                .thenReturn(new OrderCommandResult(1001L, "ORD2026", OrderStatus.PAID, false));
        OpenOrderPaidPayload payload = new OpenOrderPaidPayload("SO-1", 55L, "buyer-1", true,
                10000L, 500L,
                List.of(new OpenOrderPaidPayload.ItemPayload("item-1", "sku-1", "cat-1", "商品A", 2, 9500L, 9000L)),
                PAID_AT);

        OpenCallbackResult result = service.handleOrderPaid(principal, payload, RAW_JSON);

        ArgumentCaptor<CreatePaidOrderCommand> captor = ArgumentCaptor.forClass(CreatePaidOrderCommand.class);
        verify(orderCommandFacade).createPaidOrder(captor.capture());
        CreatePaidOrderCommand command = captor.getValue();
        assertThat(command.channelCode()).isEqualTo(CHANNEL_CODE);
        assertThat(command.externalOrderNo()).isEqualTo("SO-1");
        assertThat(command.directDistributorId()).isEqualTo(55L);
        assertThat(command.buyerExternalId()).isEqualTo("buyer-1");
        assertThat(command.isSelfPurchase()).isTrue();
        assertThat(command.totalPaidAmount()).isEqualTo(10000L);
        assertThat(command.freightAmount()).isEqualTo(500L);
        assertThat(command.items()).containsExactly(
                new OrderCommandFacade.ItemInput("item-1", "sku-1", "cat-1", "商品A", 2, 9500L, 9000L));
        assertThat(command.paidAt()).isEqualTo(PAID_AT);

        OpenCallbackResult expected = new OpenCallbackResult(
                EVENT_ID, "ORDER_PAID", 1001L, "ORD2026", null, null, "PAID", null, false);
        assertThat(result).isEqualTo(expected);
        verify(callbackLogTransactionService).claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, CallbackEventType.ORDER_PAID, SANITIZED_JSON);
        verify(payloadSanitizer).sanitizeJson(RAW_JSON);
        ArgumentCaptor<String> summaryCaptor = ArgumentCaptor.forClass(String.class);
        verify(callbackLogTransactionService).markProcessed(eq(LOG_ID), summaryCaptor.capture());
        assertThat(objectMapper.readValue(summaryCaptor.getValue(), OpenCallbackResult.class)).isEqualTo(expected);
        verify(callbackLogTransactionService, never()).markFailed(anyLong(), anyString());
    }

    static Stream<Arguments> fulfillmentRoutes() {
        return Stream.of(
                Arguments.of(CallbackEventType.ORDER_SHIPPED, OrderStatus.SHIPPED,
                        (Function<OpenOrderCallbackService, OpenCallbackResult>) s ->
                                s.handleOrderShipped(principal(),
                                        new OpenOrderFulfillmentPayload("SO-1", PAID_AT, null), RAW_JSON)),
                Arguments.of(CallbackEventType.ORDER_RECEIVED, OrderStatus.RECEIVED,
                        (Function<OpenOrderCallbackService, OpenCallbackResult>) s ->
                                s.handleOrderReceived(principal(),
                                        new OpenOrderFulfillmentPayload("SO-1", null, PAID_AT), RAW_JSON)),
                Arguments.of(CallbackEventType.ORDER_COMPLETED, OrderStatus.SETTLED,
                        (Function<OpenOrderCallbackService, OpenCallbackResult>) s ->
                                s.handleOrderCompleted(principal(),
                                        new OpenOrderFulfillmentPayload("SO-1", null, PAID_AT), RAW_JSON)));
    }

    private static OpenCallbackPrincipal principal() {
        return new OpenCallbackPrincipal(TENANT_ID, CHANNEL_ID, CHANNEL_CODE, "ak_test",
                EVENT_ID, "nonce-1", 1_800_000_000L);
    }

    @ParameterizedTest
    @MethodSource("fulfillmentRoutes")
    void fulfillmentCommandsRouteToMatchingFacadeMethod(CallbackEventType eventType,
                                                       OrderStatus status,
                                                       Function<OpenOrderCallbackService, OpenCallbackResult> invoker)
            throws Exception {
        givenProceed(eventType);
        switch (eventType) {
            case ORDER_SHIPPED -> when(orderCommandFacade.markShipped(any()))
                    .thenReturn(new OrderCommandResult(1001L, "ORD2026", status, false));
            case ORDER_RECEIVED -> when(orderCommandFacade.markReceived(any()))
                    .thenReturn(new OrderCommandResult(1001L, "ORD2026", status, false));
            case ORDER_COMPLETED -> when(orderCommandFacade.markCompleted(any()))
                    .thenReturn(new OrderCommandResult(1001L, "ORD2026", status, true));
            default -> throw new IllegalArgumentException(eventType.name());
        }

        OpenCallbackResult result = invoker.apply(service);

        String code = null;
        switch (eventType) {
            case ORDER_SHIPPED -> {
                ArgumentCaptor<MarkOrderShippedCommand> captor = ArgumentCaptor.forClass(MarkOrderShippedCommand.class);
                verify(orderCommandFacade).markShipped(captor.capture());
                code = captor.getValue().channelCode();
                assertThat(captor.getValue().externalOrderNo()).isEqualTo("SO-1");
                assertThat(captor.getValue().shippedAt()).isEqualTo(PAID_AT);
            }
            case ORDER_RECEIVED -> {
                ArgumentCaptor<MarkOrderReceivedCommand> captor = ArgumentCaptor.forClass(MarkOrderReceivedCommand.class);
                verify(orderCommandFacade).markReceived(captor.capture());
                code = captor.getValue().channelCode();
                assertThat(captor.getValue().externalOrderNo()).isEqualTo("SO-1");
                assertThat(captor.getValue().receivedAt()).isEqualTo(PAID_AT);
            }
            case ORDER_COMPLETED -> {
                ArgumentCaptor<MarkOrderCompletedCommand> captor = ArgumentCaptor.forClass(MarkOrderCompletedCommand.class);
                verify(orderCommandFacade).markCompleted(captor.capture());
                code = captor.getValue().channelCode();
                assertThat(captor.getValue().externalOrderNo()).isEqualTo("SO-1");
                assertThat(captor.getValue().receivedAt()).isEqualTo(PAID_AT);
            }
            default -> throw new IllegalArgumentException(eventType.name());
        }
        assertThat(code).isEqualTo(CHANNEL_CODE);
        OpenCallbackResult expected = new OpenCallbackResult(
                EVENT_ID, eventType.name(), 1001L, "ORD2026", null, null, status.name(), null, false);
        assertThat(result).isEqualTo(expected);
        verify(callbackLogTransactionService).claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, eventType, SANITIZED_JSON);
        ArgumentCaptor<String> summaryCaptor = ArgumentCaptor.forClass(String.class);
        verify(callbackLogTransactionService).markProcessed(eq(LOG_ID), summaryCaptor.capture());
        assertThat(objectMapper.readValue(summaryCaptor.getValue(), OpenCallbackResult.class)).isEqualTo(expected);
        verify(callbackLogTransactionService, never()).markFailed(anyLong(), anyString());
    }

    @Test
    void handleReverseApplyRoutesToApplyReverseOrderWithPrincipalChannelCode() throws Exception {
        givenProceed(CallbackEventType.REVERSE_APPLIED);
        when(orderCommandFacade.applyReverseOrder(any())).thenReturn(new ReverseOrderCommandResult(
                2001L, "REV2026", ReverseOrderStatus.PROCESSING, 1001L, "ORD2026", OrderStatus.RECEIVED, false));
        OpenReverseActionPayload payload = reversePayload();

        OpenCallbackResult result = service.handleReverseApply(principal, payload, RAW_JSON);

        ArgumentCaptor<ApplyReverseOrderCommand> captor = ArgumentCaptor.forClass(ApplyReverseOrderCommand.class);
        verify(orderCommandFacade).applyReverseOrder(captor.capture());
        ApplyReverseOrderCommand command = captor.getValue();
        assertThat(command.channelCode()).isEqualTo(CHANNEL_CODE);
        assertThat(command.externalOrderNo()).isEqualTo("SO-1");
        assertThat(command.externalReverseNo()).isEqualTo("RV-1");
        assertThat(command.reverseType()).isEqualTo(ReverseType.RETURN_REFUND);
        assertThat(command.refundAmount()).isEqualTo(3000L);
        assertThat(command.items()).containsExactly(
                new OrderCommandFacade.ReverseItemInput("item-1", 88L, 3000L, 1));
        assertThat(command.appliedAt()).isEqualTo(PAID_AT);

        OpenCallbackResult expected = new OpenCallbackResult(
                EVENT_ID, "REVERSE_APPLIED", 1001L, "ORD2026", 2001L, "REV2026",
                "RECEIVED", "PROCESSING", false);
        assertThat(result).isEqualTo(expected);
        verify(callbackLogTransactionService).claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, CallbackEventType.REVERSE_APPLIED, SANITIZED_JSON);
        ArgumentCaptor<String> summaryCaptor = ArgumentCaptor.forClass(String.class);
        verify(callbackLogTransactionService).markProcessed(eq(LOG_ID), summaryCaptor.capture());
        assertThat(objectMapper.readValue(summaryCaptor.getValue(), OpenCallbackResult.class)).isEqualTo(expected);
    }

    @Test
    void handleReverseRefundRoutesToRefundReverseOrderWithPrincipalChannelCode() throws Exception {
        givenProceed(CallbackEventType.REVERSE_REFUNDED);
        when(orderCommandFacade.refundReverseOrder(any())).thenReturn(new ReverseOrderCommandResult(
                2001L, "REV2026", ReverseOrderStatus.REFUNDED, 1001L, "ORD2026", OrderStatus.CLOSED, false));
        OpenReverseActionPayload payload = reversePayload();

        OpenCallbackResult result = service.handleReverseRefund(principal, payload, RAW_JSON);

        ArgumentCaptor<RefundReverseOrderCommand> captor = ArgumentCaptor.forClass(RefundReverseOrderCommand.class);
        verify(orderCommandFacade).refundReverseOrder(captor.capture());
        RefundReverseOrderCommand command = captor.getValue();
        assertThat(command.channelCode()).isEqualTo(CHANNEL_CODE);
        assertThat(command.externalOrderNo()).isEqualTo("SO-1");
        assertThat(command.externalReverseNo()).isEqualTo("RV-1");
        assertThat(command.reverseType()).isEqualTo(ReverseType.RETURN_REFUND);
        assertThat(command.refundAmount()).isEqualTo(3000L);
        assertThat(command.items()).containsExactly(
                new OrderCommandFacade.ReverseItemInput("item-1", 88L, 3000L, 1));
        assertThat(command.refundedAt()).isEqualTo(PAID_AT);

        OpenCallbackResult expected = new OpenCallbackResult(
                EVENT_ID, "REVERSE_REFUNDED", 1001L, "ORD2026", 2001L, "REV2026",
                "CLOSED", "REFUNDED", false);
        assertThat(result).isEqualTo(expected);
        verify(callbackLogTransactionService).claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, CallbackEventType.REVERSE_REFUNDED, SANITIZED_JSON);
        ArgumentCaptor<String> summaryCaptor = ArgumentCaptor.forClass(String.class);
        verify(callbackLogTransactionService).markProcessed(eq(LOG_ID), summaryCaptor.capture());
        assertThat(objectMapper.readValue(summaryCaptor.getValue(), OpenCallbackResult.class)).isEqualTo(expected);
    }

    @Test
    void handleReverseCloseRoutesToCloseReverseOrderWithPrincipalChannelCode() throws Exception {
        givenProceed(CallbackEventType.REVERSE_CLOSED);
        when(orderCommandFacade.closeReverseOrder(any())).thenReturn(new ReverseOrderCommandResult(
                2001L, "REV2026", ReverseOrderStatus.CLOSED, 1001L, "ORD2026", OrderStatus.RECEIVED, false));
        OpenReverseClosePayload payload = new OpenReverseClosePayload("SO-1", "RV-1", PAID_AT);

        OpenCallbackResult result = service.handleReverseClose(principal, payload, RAW_JSON);

        ArgumentCaptor<CloseReverseOrderCommand> captor = ArgumentCaptor.forClass(CloseReverseOrderCommand.class);
        verify(orderCommandFacade).closeReverseOrder(captor.capture());
        CloseReverseOrderCommand command = captor.getValue();
        assertThat(command.channelCode()).isEqualTo(CHANNEL_CODE);
        assertThat(command.externalOrderNo()).isEqualTo("SO-1");
        assertThat(command.externalReverseNo()).isEqualTo("RV-1");
        assertThat(command.closedAt()).isEqualTo(PAID_AT);

        OpenCallbackResult expected = new OpenCallbackResult(
                EVENT_ID, "REVERSE_CLOSED", 1001L, "ORD2026", 2001L, "REV2026",
                "RECEIVED", "CLOSED", false);
        assertThat(result).isEqualTo(expected);
        verify(callbackLogTransactionService).claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, CallbackEventType.REVERSE_CLOSED, SANITIZED_JSON);
        ArgumentCaptor<String> summaryCaptor = ArgumentCaptor.forClass(String.class);
        verify(callbackLogTransactionService).markProcessed(eq(LOG_ID), summaryCaptor.capture());
        assertThat(objectMapper.readValue(summaryCaptor.getValue(), OpenCallbackResult.class)).isEqualTo(expected);
    }

    @Test
    void absentOptionalTimesPassNullToFacadeForServerSideFallback() {
        givenProceed(CallbackEventType.ORDER_PAID);
        when(orderCommandFacade.createPaidOrder(any()))
                .thenReturn(new OrderCommandResult(1001L, "ORD2026", OrderStatus.PAID, false));
        OpenOrderPaidPayload paid = new OpenOrderPaidPayload("SO-1", 55L, "buyer-1", false,
                10000L, 0L,
                List.of(new OpenOrderPaidPayload.ItemPayload("item-1", "sku-1", "cat-1", "商品A", 1, 10000L, null)),
                null);

        service.handleOrderPaid(principal, paid, RAW_JSON);

        ArgumentCaptor<CreatePaidOrderCommand> captor = ArgumentCaptor.forClass(CreatePaidOrderCommand.class);
        verify(orderCommandFacade).createPaidOrder(captor.capture());
        assertThat(captor.getValue().paidAt()).isNull();

        givenProceed(CallbackEventType.ORDER_SHIPPED);
        when(orderCommandFacade.markShipped(any()))
                .thenReturn(new OrderCommandResult(1001L, "ORD2026", OrderStatus.SHIPPED, false));
        service.handleOrderShipped(principal, new OpenOrderFulfillmentPayload("SO-1", null, null), RAW_JSON);
        ArgumentCaptor<MarkOrderShippedCommand> shippedCaptor = ArgumentCaptor.forClass(MarkOrderShippedCommand.class);
        verify(orderCommandFacade).markShipped(shippedCaptor.capture());
        assertThat(shippedCaptor.getValue().shippedAt()).isNull();
    }

    @Test
    void replayProcessedSkipsFacadeAndReturnsCachedResultMarkedReplay() throws Exception {
        OpenCallbackResult cached = new OpenCallbackResult(
                EVENT_ID, "ORDER_SHIPPED", 1001L, "ORD2026", null, null, "SHIPPED", null, false);
        when(callbackLogTransactionService.claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, CallbackEventType.ORDER_SHIPPED, SANITIZED_JSON))
                .thenReturn(CallbackClaimResult.replay(LOG_ID, objectMapper.writeValueAsString(cached)));

        OpenCallbackResult result = service.handleOrderShipped(
                principal, new OpenOrderFulfillmentPayload("SO-1", null, null), RAW_JSON);

        assertThat(result).isEqualTo(new OpenCallbackResult(
                EVENT_ID, "ORDER_SHIPPED", 1001L, "ORD2026", null, null, "SHIPPED", null, true));
        verifyNoInteractions(orderCommandFacade);
        verify(callbackLogTransactionService, never()).markProcessed(anyLong(), anyString());
        verify(callbackLogTransactionService, never()).markFailed(anyLong(), anyString());
    }

    @Test
    void replayProcessedWithoutCachedResultReturnsMinimalFallback() {
        when(callbackLogTransactionService.claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, CallbackEventType.REVERSE_CLOSED, SANITIZED_JSON))
                .thenReturn(CallbackClaimResult.replay(LOG_ID, null));

        OpenCallbackResult result = service.handleReverseClose(
                principal, new OpenReverseClosePayload("SO-1", "RV-1", null), RAW_JSON);

        assertThat(result).isEqualTo(new OpenCallbackResult(
                EVENT_ID, "REVERSE_CLOSED", null, null, null, null, null, null, true));
        verifyNoInteractions(orderCommandFacade);
        verify(callbackLogTransactionService, never()).markProcessed(anyLong(), anyString());
        verify(callbackLogTransactionService, never()).markFailed(anyLong(), anyString());
    }

    @Test
    void businessExceptionMarksFailedAndRethrowsOriginal() {
        givenProceed(CallbackEventType.ORDER_PAID);
        BusinessException failure = new BusinessException(
                ErrorCode.ORDER_STATE_INVALID, "订单当前状态不允许该操作");
        when(orderCommandFacade.createPaidOrder(any())).thenThrow(failure);
        OpenOrderPaidPayload payload = new OpenOrderPaidPayload("SO-1", 55L, "buyer-1", false,
                10000L, 0L,
                List.of(new OpenOrderPaidPayload.ItemPayload("item-1", "sku-1", "cat-1", "商品A", 1, 10000L, null)),
                null);

        assertThatThrownBy(() -> service.handleOrderPaid(principal, payload, RAW_JSON))
                .isSameAs(failure);

        verify(callbackLogTransactionService).markFailed(LOG_ID, "42207: 订单当前状态不允许该操作");
        verify(callbackLogTransactionService, never()).markProcessed(anyLong(), anyString());
    }

    @Test
    void runtimeExceptionMarksFailedAndRethrowsOriginal() {
        givenProceed(CallbackEventType.REVERSE_REFUNDED);
        IllegalStateException failure = new IllegalStateException("boom");
        when(orderCommandFacade.refundReverseOrder(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.handleReverseRefund(principal, reversePayload(), RAW_JSON))
                .isSameAs(failure);

        verify(callbackLogTransactionService).markFailed(LOG_ID, "IllegalStateException: boom");
        verify(callbackLogTransactionService, never()).markProcessed(anyLong(), anyString());
    }

    @Test
    void sanitizesRawPayloadBeforeClaimingCallbackLog() {
        CallbackPayloadSanitizer realSanitizer = new CallbackPayloadSanitizer(objectMapper);
        service = new OpenOrderCallbackService(
                realSanitizer, callbackLogTransactionService, orderCommandFacade, objectMapper);
        when(callbackLogTransactionService.claimOrReplay(eq(TENANT_ID), eq(CHANNEL_CODE), eq(EVENT_ID),
                eq(CallbackEventType.ORDER_PAID), anyString())).thenReturn(CallbackClaimResult.proceed(LOG_ID));
        when(orderCommandFacade.createPaidOrder(any()))
                .thenReturn(new OrderCommandResult(1001L, "ORD2026", OrderStatus.PAID, false));
        String raw = "{\"externalOrderNo\":\"SO-1\",\"mobile\":\"13800000000\",\"buyer\":{\"idCard\":\"110101\"}}";
        OpenOrderPaidPayload payload = new OpenOrderPaidPayload("SO-1", 55L, "buyer-1", false,
                10000L, 0L,
                List.of(new OpenOrderPaidPayload.ItemPayload("item-1", "sku-1", "cat-1", "商品A", 1, 10000L, null)),
                null);

        service.handleOrderPaid(principal, payload, raw);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(callbackLogTransactionService).claimOrReplay(eq(TENANT_ID), eq(CHANNEL_CODE), eq(EVENT_ID),
                eq(CallbackEventType.ORDER_PAID), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue())
                .contains("\"mobile\":\"***\"")
                .contains("\"idCard\":\"***\"")
                .doesNotContain("13800000000")
                .doesNotContain("110101");
    }

    private void givenProceed(CallbackEventType eventType) {
        when(callbackLogTransactionService.claimOrReplay(
                TENANT_ID, CHANNEL_CODE, EVENT_ID, eventType, SANITIZED_JSON))
                .thenReturn(CallbackClaimResult.proceed(LOG_ID));
    }

    private static OpenReverseActionPayload reversePayload() {
        return new OpenReverseActionPayload("SO-1", "RV-1", ReverseType.RETURN_REFUND, 3000L,
                List.of(new OpenReverseActionPayload.ReverseItemPayload("item-1", 88L, 3000L, 1)),
                PAID_AT, PAID_AT);
    }
}
