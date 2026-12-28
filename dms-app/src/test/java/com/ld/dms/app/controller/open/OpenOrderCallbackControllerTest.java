package com.ld.dms.app.controller.open;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.integration.api.OpenCallbackContext;
import com.ld.dms.integration.api.OpenCallbackPrincipal;
import com.ld.dms.integration.application.open.OpenCallbackResult;
import com.ld.dms.integration.application.open.OpenOrderCallbackService;
import com.ld.dms.integration.application.open.OpenOrderFulfillmentPayload;
import com.ld.dms.integration.application.open.OpenOrderPaidPayload;
import com.ld.dms.integration.application.open.OpenReverseActionPayload;
import com.ld.dms.integration.application.open.OpenReverseClosePayload;
import com.ld.dms.order.domain.ReverseType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OpenOrderCallbackControllerTest {

    private static final String TRACE_ID = "trace-open-callback-test";
    private static final OpenCallbackPrincipal PRINCIPAL = new OpenCallbackPrincipal(
            10L, 7L, "MALL01", "ak_test", "evt-1", "nonce-1", 1767225600L);

    private OpenOrderCallbackService callbackService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        MDC.put(TraceConstants.MDC_TRACE_ID, TRACE_ID);
        callbackService = mock(OpenOrderCallbackService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OpenOrderCallbackController(callbackService, new ObjectMapper().findAndRegisterModules()))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        OpenCallbackContext.clear();
        MDC.remove(TraceConstants.MDC_TRACE_ID);
    }

    @Test
    void handleOrderPaidMapsRequestAndRawPayload() throws Exception {
        when(callbackService.handleOrderPaid(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenReturn(paidResult());
        String body = """
                {"externalOrderNo":"EXT-PAID-1","directDistributorId":5,"buyerExternalId":"BUYER-1",
                "isSelfPurchase":false,"totalPaidAmount":1000,"freightAmount":100,
                "items":[{"externalItemId":"ITEM-1","externalSkuId":"SKU-1","externalCategoryId":"CAT-1",
                "skuName":"商品A","quantity":2,"paidAmount":900,"commissionableAmount":800}]}
                """;
        OpenCallbackContext.set(PRINCIPAL);
        try {
            mockMvc.perform(post("/api/open/v1/orders/paid")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.traceId").value(TRACE_ID))
                    .andExpect(jsonPath("$.data.eventId").value("evt-1"))
                    .andExpect(jsonPath("$.data.orderNo").value("ORD-1"));
        } finally {
            OpenCallbackContext.clear();
        }

        ArgumentCaptor<OpenOrderPaidPayload> payloadCaptor =
                ArgumentCaptor.forClass(OpenOrderPaidPayload.class);
        ArgumentCaptor<String> rawCaptor = ArgumentCaptor.forClass(String.class);
        verify(callbackService).handleOrderPaid(eq(PRINCIPAL), payloadCaptor.capture(), rawCaptor.capture());
        OpenOrderPaidPayload payload = payloadCaptor.getValue();
        assertThat(payload.externalOrderNo()).isEqualTo("EXT-PAID-1");
        assertThat(payload.directDistributorId()).isEqualTo(5L);
        assertThat(payload.buyerExternalId()).isEqualTo("BUYER-1");
        assertThat(payload.isSelfPurchase()).isFalse();
        assertThat(payload.totalPaidAmount()).isEqualTo(1000L);
        assertThat(payload.freightAmount()).isEqualTo(100L);
        assertThat(payload.items()).containsExactly(new OpenOrderPaidPayload.ItemPayload(
                "ITEM-1", "SKU-1", "CAT-1", "商品A", 2, 900L, 800L));
        assertThat(rawCaptor.getValue()).contains("\"externalOrderNo\":\"EXT-PAID-1\"")
                .doesNotContain("channelCode");
    }

    @Test
    void handleFulfillmentEndpointsMapExternalOrderNo() throws Exception {
        OpenCallbackResult result = paidResult();
        when(callbackService.handleOrderShipped(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenReturn(result);
        when(callbackService.handleOrderReceived(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenReturn(result);
        when(callbackService.handleOrderCompleted(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenReturn(result);
        OpenCallbackContext.set(PRINCIPAL);
        try {
            for (String path : List.of("shipped", "received", "completed")) {
                mockMvc.perform(post("/api/open/v1/orders/" + path)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"externalOrderNo\":\"EXT-" + path + "\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.traceId").value(TRACE_ID))
                        .andExpect(jsonPath("$.data.orderNo").value("ORD-1"));
            }
        } finally {
            OpenCallbackContext.clear();
        }

        ArgumentCaptor<OpenOrderFulfillmentPayload> shippedCaptor =
                ArgumentCaptor.forClass(OpenOrderFulfillmentPayload.class);
        ArgumentCaptor<OpenOrderFulfillmentPayload> receivedCaptor =
                ArgumentCaptor.forClass(OpenOrderFulfillmentPayload.class);
        ArgumentCaptor<OpenOrderFulfillmentPayload> completedCaptor =
                ArgumentCaptor.forClass(OpenOrderFulfillmentPayload.class);
        verify(callbackService).handleOrderShipped(eq(PRINCIPAL), shippedCaptor.capture(), anyString());
        verify(callbackService).handleOrderReceived(eq(PRINCIPAL), receivedCaptor.capture(), anyString());
        verify(callbackService).handleOrderCompleted(eq(PRINCIPAL), completedCaptor.capture(), anyString());
        assertThat(shippedCaptor.getValue().externalOrderNo()).isEqualTo("EXT-shipped");
        assertThat(receivedCaptor.getValue().externalOrderNo()).isEqualTo("EXT-received");
        assertThat(completedCaptor.getValue().externalOrderNo()).isEqualTo("EXT-completed");
    }

    @Test
    void handleReverseApplyAndRefundMapReversePayload() throws Exception {
        OpenCallbackResult result = reverseResult();
        when(callbackService.handleReverseApply(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenReturn(result);
        when(callbackService.handleReverseRefund(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenReturn(result);
        String body = """
                {"externalOrderNo":"EXT-1","externalReverseNo":"REV-1","reverseType":"RETURN_REFUND",
                "refundAmount":500,
                "items":[{"externalItemId":"ITEM-1","orderItemId":12,"refundAmount":500,"refundQuantity":1}]}
                """;
        OpenCallbackContext.set(PRINCIPAL);
        try {
            for (String path : List.of("apply", "refund")) {
                mockMvc.perform(post("/api/open/v1/orders/reverse/" + path)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.reverseNo").value("REV-ORD-1"));
            }
        } finally {
            OpenCallbackContext.clear();
        }

        ArgumentCaptor<OpenReverseActionPayload> applyCaptor =
                ArgumentCaptor.forClass(OpenReverseActionPayload.class);
        ArgumentCaptor<OpenReverseActionPayload> refundCaptor =
                ArgumentCaptor.forClass(OpenReverseActionPayload.class);
        verify(callbackService).handleReverseApply(eq(PRINCIPAL), applyCaptor.capture(), anyString());
        verify(callbackService).handleReverseRefund(eq(PRINCIPAL), refundCaptor.capture(), anyString());
        OpenReverseActionPayload expected = new OpenReverseActionPayload(
                "EXT-1", "REV-1", ReverseType.RETURN_REFUND, 500L,
                List.of(new OpenReverseActionPayload.ReverseItemPayload("ITEM-1", 12L, 500L, 1)));
        assertThat(applyCaptor.getValue()).isEqualTo(expected);
        assertThat(refundCaptor.getValue()).isEqualTo(expected);
    }

    @Test
    void handleReverseCloseMapsExternalNumbers() throws Exception {
        when(callbackService.handleReverseClose(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenReturn(reverseResult());
        OpenCallbackContext.set(PRINCIPAL);
        try {
            mockMvc.perform(post("/api/open/v1/orders/reverse/close")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"externalOrderNo\":\"EXT-1\",\"externalReverseNo\":\"REV-1\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.eventId").value("evt-rev-1"));
        } finally {
            OpenCallbackContext.clear();
        }

        ArgumentCaptor<OpenReverseClosePayload> captor =
                ArgumentCaptor.forClass(OpenReverseClosePayload.class);
        verify(callbackService).handleReverseClose(eq(PRINCIPAL), captor.capture(), anyString());
        assertThat(captor.getValue()).isEqualTo(new OpenReverseClosePayload("EXT-1", "REV-1"));
    }

    @Test
    void rejectsRequestMissingRequiredFieldsWith400() throws Exception {
        OpenCallbackContext.set(PRINCIPAL);
        try {
            mockMvc.perform(post("/api/open/v1/orders/paid")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"externalOrderNo\":\"EXT-1\",\"directDistributorId\":5,"
                                    + "\"isSelfPurchase\":false,\"totalPaidAmount\":1000,"
                                    + "\"freightAmount\":0,\"items\":[]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40000));
        } finally {
            OpenCallbackContext.clear();
        }
    }

    @Test
    void rejectsRequestWhenOpenCallbackContextIsMissingWith401() throws Exception {
        mockMvc.perform(post("/api/open/v1/orders/paid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"externalOrderNo\":\"EXT-1\",\"directDistributorId\":5,"
                                + "\"isSelfPurchase\":false,\"totalPaidAmount\":1000,"
                                + "\"freightAmount\":0,\"items\":[{\"externalItemId\":\"ITEM-1\","
                                + "\"skuName\":\"商品A\",\"quantity\":1,\"paidAmount\":1000}]}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void passesThroughDownstreamBusinessExceptionAs422() throws Exception {
        when(callbackService.handleOrderShipped(eq(PRINCIPAL), org.mockito.ArgumentMatchers.any(),
                anyString())).thenThrow(new BusinessException(ErrorCode.ORDER_STATE_INVALID));
        OpenCallbackContext.set(PRINCIPAL);
        try {
            mockMvc.perform(post("/api/open/v1/orders/shipped")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"externalOrderNo\":\"EXT-1\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value(42207))
                    .andExpect(jsonPath("$.traceId").value(TRACE_ID));
        } finally {
            OpenCallbackContext.clear();
        }
    }

    private static OpenCallbackResult paidResult() {
        return new OpenCallbackResult("evt-1", "ORDER_PAID", 1L, "ORD-1",
                null, null, "PAID", null, false);
    }

    private static OpenCallbackResult reverseResult() {
        return new OpenCallbackResult("evt-rev-1", "REVERSE_APPLIED", 1L, "ORD-1",
                2L, "REV-ORD-1", "PAID", "PROCESSING", false);
    }
}
