package com.ld.dms.integration.application.open;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.integration.api.OpenCallbackPrincipal;
import com.ld.dms.integration.application.callback.CallbackClaimAction;
import com.ld.dms.integration.application.callback.CallbackClaimResult;
import com.ld.dms.integration.application.callback.CallbackLogTransactionService;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.order.api.OrderCommandFacade;
import com.ld.dms.order.api.OrderCommandFacade.ApplyReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CloseReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderReceivedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderShippedCommand;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderCommandFacade.RefundReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ReverseItemInput;
import com.ld.dms.order.api.OrderCommandFacade.ReverseOrderCommandResult;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Function;

/**
 * 开放回调 7 命令路由分发：脱敏入库、幂等回放、强制绑定验签上下文 channelCode、
 * FAILED 留痕后原样透传下游异常。
 */
@Service
public class OpenOrderCallbackService {

    private final CallbackPayloadSanitizer payloadSanitizer;
    private final CallbackLogTransactionService callbackLogTransactionService;
    private final OrderCommandFacade orderCommandFacade;
    private final ObjectMapper objectMapper;

    public OpenOrderCallbackService(CallbackPayloadSanitizer payloadSanitizer,
                                    CallbackLogTransactionService callbackLogTransactionService,
                                    OrderCommandFacade orderCommandFacade,
                                    ObjectMapper objectMapper) {
        this.payloadSanitizer = payloadSanitizer;
        this.callbackLogTransactionService = callbackLogTransactionService;
        this.orderCommandFacade = orderCommandFacade;
        this.objectMapper = objectMapper;
    }

    public OpenCallbackResult handleOrderPaid(OpenCallbackPrincipal principal,
                                              OpenOrderPaidPayload payload,
                                              String rawPayloadJson) {
        return executeForward(principal, CallbackEventType.ORDER_PAID, rawPayloadJson,
                channelCode -> orderCommandFacade.createPaidOrder(new CreatePaidOrderCommand(
                        channelCode,
                        payload.externalOrderNo(),
                        payload.directDistributorId(),
                        payload.buyerExternalId(),
                        payload.isSelfPurchase(),
                        payload.totalPaidAmount(),
                        payload.freightAmount(),
                        toItemInputs(payload.items()),
                        payload.paidAt())));
    }

    public OpenCallbackResult handleOrderShipped(OpenCallbackPrincipal principal,
                                                 OpenOrderFulfillmentPayload payload,
                                                 String rawPayloadJson) {
        return executeForward(principal, CallbackEventType.ORDER_SHIPPED, rawPayloadJson,
                channelCode -> orderCommandFacade.markShipped(new MarkOrderShippedCommand(
                        channelCode, payload.externalOrderNo(), payload.shippedAt())));
    }

    public OpenCallbackResult handleOrderReceived(OpenCallbackPrincipal principal,
                                                  OpenOrderFulfillmentPayload payload,
                                                  String rawPayloadJson) {
        return executeForward(principal, CallbackEventType.ORDER_RECEIVED, rawPayloadJson,
                channelCode -> orderCommandFacade.markReceived(new MarkOrderReceivedCommand(
                        channelCode, payload.externalOrderNo(), payload.receivedAt())));
    }

    public OpenCallbackResult handleOrderCompleted(OpenCallbackPrincipal principal,
                                                   OpenOrderFulfillmentPayload payload,
                                                   String rawPayloadJson) {
        return executeForward(principal, CallbackEventType.ORDER_COMPLETED, rawPayloadJson,
                channelCode -> orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(
                        channelCode, payload.externalOrderNo(), payload.receivedAt())));
    }

    public OpenCallbackResult handleReverseApply(OpenCallbackPrincipal principal,
                                                 OpenReverseActionPayload payload,
                                                 String rawPayloadJson) {
        return executeReverse(principal, CallbackEventType.REVERSE_APPLIED, rawPayloadJson,
                channelCode -> orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                        channelCode,
                        payload.externalOrderNo(),
                        payload.externalReverseNo(),
                        payload.reverseType(),
                        payload.refundAmount(),
                        toReverseItemInputs(payload.items()),
                        payload.appliedAt())));
    }

    public OpenCallbackResult handleReverseRefund(OpenCallbackPrincipal principal,
                                                  OpenReverseActionPayload payload,
                                                  String rawPayloadJson) {
        return executeReverse(principal, CallbackEventType.REVERSE_REFUNDED, rawPayloadJson,
                channelCode -> orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                        channelCode,
                        payload.externalOrderNo(),
                        payload.externalReverseNo(),
                        payload.reverseType(),
                        payload.refundAmount(),
                        toReverseItemInputs(payload.items()),
                        payload.refundedAt())));
    }

    public OpenCallbackResult handleReverseClose(OpenCallbackPrincipal principal,
                                                 OpenReverseClosePayload payload,
                                                 String rawPayloadJson) {
        return executeReverse(principal, CallbackEventType.REVERSE_CLOSED, rawPayloadJson,
                channelCode -> orderCommandFacade.closeReverseOrder(new CloseReverseOrderCommand(
                        channelCode, payload.externalOrderNo(), payload.externalReverseNo(), payload.closedAt())));
    }

    private OpenCallbackResult executeForward(OpenCallbackPrincipal principal,
                                              CallbackEventType eventType,
                                              String rawPayloadJson,
                                              Function<String, OrderCommandResult> invoker) {
        return execute(principal, eventType, rawPayloadJson, channelCode -> {
            OrderCommandResult result = invoker.apply(channelCode);
            return new OpenCallbackResult(principal.eventId(), eventType.name(),
                    result.orderId(), result.orderNo(), null, null,
                    result.orderStatus().name(), null, false);
        });
    }

    private OpenCallbackResult executeReverse(OpenCallbackPrincipal principal,
                                              CallbackEventType eventType,
                                              String rawPayloadJson,
                                              Function<String, ReverseOrderCommandResult> invoker) {
        return execute(principal, eventType, rawPayloadJson, channelCode -> {
            ReverseOrderCommandResult result = invoker.apply(channelCode);
            return new OpenCallbackResult(principal.eventId(), eventType.name(),
                    result.orderId(), result.orderNo(), result.reverseOrderId(), result.reverseNo(),
                    result.orderStatus().name(), result.status().name(), false);
        });
    }

    private OpenCallbackResult execute(OpenCallbackPrincipal principal,
                                       CallbackEventType eventType,
                                       String rawPayloadJson,
                                       Function<String, OpenCallbackResult> handler) {
        String sanitizedJson = payloadSanitizer.sanitizeJson(rawPayloadJson);
        CallbackClaimResult claim = callbackLogTransactionService.claimOrReplay(
                principal.tenantId(), principal.channelCode(), principal.eventId(), eventType, sanitizedJson);
        if (claim.action() == CallbackClaimAction.REPLAY_PROCESSED) {
            return replayResult(principal, eventType, claim.cachedResultJson());
        }
        long logId = claim.logId();
        try {
            OpenCallbackResult result = handler.apply(principal.channelCode());
            callbackLogTransactionService.markProcessed(logId, serialize(result));
            return result;
        } catch (BusinessException ex) {
            callbackLogTransactionService.markFailed(logId, ex.getErrorCode().code() + ": " + ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            callbackLogTransactionService.markFailed(logId, ex.getClass().getSimpleName() + ": " + ex.getMessage());
            throw ex;
        }
    }

    private OpenCallbackResult replayResult(OpenCallbackPrincipal principal,
                                            CallbackEventType eventType,
                                            String cachedResultJson) {
        if (cachedResultJson == null || cachedResultJson.isBlank()) {
            return new OpenCallbackResult(principal.eventId(), eventType.name(),
                    null, null, null, null, null, null, true);
        }
        try {
            OpenCallbackResult cached = objectMapper.readValue(cachedResultJson, OpenCallbackResult.class);
            return new OpenCallbackResult(cached.eventId(), cached.eventType(),
                    cached.orderId(), cached.orderNo(), cached.reverseOrderId(), cached.reverseNo(),
                    cached.orderStatus(), cached.reverseStatus(), true);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize cached callback result", e);
        }
    }

    private String serialize(OpenCallbackResult result) {
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize callback result", e);
        }
    }

    private static List<ItemInput> toItemInputs(List<OpenOrderPaidPayload.ItemPayload> items) {
        return items == null ? null : items.stream()
                .map(item -> new ItemInput(
                        item.externalItemId(), item.externalSkuId(), item.externalCategoryId(),
                        item.skuName(), item.quantity(), item.paidAmount(), item.commissionableAmount()))
                .toList();
    }

    private static List<ReverseItemInput> toReverseItemInputs(List<OpenReverseActionPayload.ReverseItemPayload> items) {
        return items == null ? null : items.stream()
                .map(item -> new ReverseItemInput(
                        item.externalItemId(), item.orderItemId(), item.refundAmount(), item.refundQuantity()))
                .toList();
    }
}
