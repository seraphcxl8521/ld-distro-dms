package com.ld.dms.app.controller.open;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.security.open.CachedBodyHttpServletRequest;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.integration.api.OpenCallbackContext;
import com.ld.dms.integration.api.OpenCallbackPrincipal;
import com.ld.dms.integration.application.open.OpenCallbackResult;
import com.ld.dms.integration.application.open.OpenOrderCallbackService;
import com.ld.dms.integration.application.open.OpenOrderFulfillmentPayload;
import com.ld.dms.integration.application.open.OpenOrderPaidPayload;
import com.ld.dms.integration.application.open.OpenReverseActionPayload;
import com.ld.dms.integration.application.open.OpenReverseClosePayload;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 开放回调 7 个强类型 POST 端点：渠道编码强制取自验签上下文，请求体脱敏与幂等由 service 处理。
 */
@RestController
@RequestMapping("/api/open/v1/orders")
public class OpenOrderCallbackController {

    private final OpenOrderCallbackService openOrderCallbackService;
    private final ObjectMapper objectMapper;

    public OpenOrderCallbackController(OpenOrderCallbackService openOrderCallbackService,
                                       ObjectMapper objectMapper) {
        this.openOrderCallbackService = openOrderCallbackService;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/paid")
    public ApiResponse<OpenCallbackResult> handleOrderPaid(HttpServletRequest httpRequest,
                                                           @Valid @RequestBody OpenOrderPaidRequest request) {
        OpenCallbackPrincipal principal = OpenCallbackContext.require();
        OpenOrderPaidPayload payload = new OpenOrderPaidPayload(
                request.externalOrderNo(),
                request.directDistributorId(),
                request.buyerExternalId(),
                request.isSelfPurchase(),
                request.totalPaidAmount(),
                request.freightAmount(),
                toItemPayloads(request.items()),
                request.paidAt());
        return success(openOrderCallbackService.handleOrderPaid(principal, payload,
                rawPayloadJson(httpRequest, request)));
    }

    @PostMapping("/shipped")
    public ApiResponse<OpenCallbackResult> handleOrderShipped(HttpServletRequest httpRequest,
                                                              @Valid @RequestBody OpenOrderFulfillmentRequest request) {
        OpenCallbackPrincipal principal = OpenCallbackContext.require();
        OpenOrderFulfillmentPayload payload = new OpenOrderFulfillmentPayload(
                request.externalOrderNo(), request.shippedAt(), request.receivedAt());
        return success(openOrderCallbackService.handleOrderShipped(principal, payload,
                rawPayloadJson(httpRequest, request)));
    }

    @PostMapping("/received")
    public ApiResponse<OpenCallbackResult> handleOrderReceived(HttpServletRequest httpRequest,
                                                               @Valid @RequestBody OpenOrderFulfillmentRequest request) {
        OpenCallbackPrincipal principal = OpenCallbackContext.require();
        OpenOrderFulfillmentPayload payload = new OpenOrderFulfillmentPayload(
                request.externalOrderNo(), request.shippedAt(), request.receivedAt());
        return success(openOrderCallbackService.handleOrderReceived(principal, payload,
                rawPayloadJson(httpRequest, request)));
    }

    @PostMapping("/completed")
    public ApiResponse<OpenCallbackResult> handleOrderCompleted(HttpServletRequest httpRequest,
                                                                @Valid @RequestBody OpenOrderFulfillmentRequest request) {
        OpenCallbackPrincipal principal = OpenCallbackContext.require();
        OpenOrderFulfillmentPayload payload = new OpenOrderFulfillmentPayload(
                request.externalOrderNo(), request.shippedAt(), request.receivedAt());
        return success(openOrderCallbackService.handleOrderCompleted(principal, payload,
                rawPayloadJson(httpRequest, request)));
    }

    @PostMapping("/reverse/apply")
    public ApiResponse<OpenCallbackResult> handleReverseApply(HttpServletRequest httpRequest,
                                                              @Valid @RequestBody OpenReverseActionRequest request) {
        OpenCallbackPrincipal principal = OpenCallbackContext.require();
        OpenReverseActionPayload payload = toReverseActionPayload(request);
        return success(openOrderCallbackService.handleReverseApply(principal, payload,
                rawPayloadJson(httpRequest, request)));
    }

    @PostMapping("/reverse/refund")
    public ApiResponse<OpenCallbackResult> handleReverseRefund(HttpServletRequest httpRequest,
                                                               @Valid @RequestBody OpenReverseActionRequest request) {
        OpenCallbackPrincipal principal = OpenCallbackContext.require();
        OpenReverseActionPayload payload = toReverseActionPayload(request);
        return success(openOrderCallbackService.handleReverseRefund(principal, payload,
                rawPayloadJson(httpRequest, request)));
    }

    @PostMapping("/reverse/close")
    public ApiResponse<OpenCallbackResult> handleReverseClose(HttpServletRequest httpRequest,
                                                              @Valid @RequestBody OpenReverseCloseRequest request) {
        OpenCallbackPrincipal principal = OpenCallbackContext.require();
        OpenReverseClosePayload payload = new OpenReverseClosePayload(
                request.externalOrderNo(), request.externalReverseNo(), request.closedAt());
        return success(openOrderCallbackService.handleReverseClose(principal, payload,
                rawPayloadJson(httpRequest, request)));
    }

    private String rawPayloadJson(HttpServletRequest httpRequest, Object requestBody) {
        if (httpRequest instanceof CachedBodyHttpServletRequest cached) {
            return new String(cached.getCachedBody(), StandardCharsets.UTF_8);
        }
        try {
            return objectMapper.writeValueAsString(requestBody);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize open callback request body", e);
        }
    }

    private static <T> ApiResponse<T> success(T data) {
        return ApiResponse.success(data, MDC.get(TraceConstants.MDC_TRACE_ID));
    }

    private static List<OpenOrderPaidPayload.ItemPayload> toItemPayloads(
            List<OpenOrderPaidRequest.ItemRequest> items) {
        return items == null ? null : items.stream()
                .map(item -> new OpenOrderPaidPayload.ItemPayload(
                        item.externalItemId(), item.externalSkuId(), item.externalCategoryId(),
                        item.skuName(), item.quantity(), item.paidAmount(), item.commissionableAmount()))
                .toList();
    }

    private static OpenReverseActionPayload toReverseActionPayload(OpenReverseActionRequest request) {
        List<OpenReverseActionPayload.ReverseItemPayload> items = request.items() == null ? null
                : request.items().stream()
                .map(item -> new OpenReverseActionPayload.ReverseItemPayload(
                        item.externalItemId(), item.orderItemId(),
                        item.refundAmount(), item.refundQuantity()))
                .toList();
        return new OpenReverseActionPayload(
                request.externalOrderNo(), request.externalReverseNo(), request.reverseType(),
                request.refundAmount(), items, request.appliedAt(), request.refundedAt());
    }
}
