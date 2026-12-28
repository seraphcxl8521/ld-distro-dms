package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.integration.application.callback.CallbackLogDetailView;
import com.ld.dms.integration.application.callback.CallbackLogItemView;
import com.ld.dms.integration.application.callback.CallbackLogQuery;
import com.ld.dms.integration.application.callback.CallbackLogTransactionService;
import com.ld.dms.integration.application.channel.ChannelConfigService;
import com.ld.dms.integration.application.channel.ChannelConfigView;
import com.ld.dms.integration.application.channel.ChannelSecretCreatedView;
import com.ld.dms.integration.application.channel.CreateChannelCommand;
import com.ld.dms.integration.application.channel.UpdateChannelCommand;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackProcessStatus;
import com.ld.dms.integration.domain.ChannelStatus;
import com.ld.dms.integration.domain.ChannelType;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantIntegrationControllerTest {

    private static final long OPERATOR_ID = 10002L;

    private ChannelConfigService channelConfigService;
    private CallbackLogTransactionService callbackLogTransactionService;
    private MockMvc channelMockMvc;
    private MockMvc callbackMockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        channelConfigService = mock(ChannelConfigService.class);
        callbackLogTransactionService = mock(CallbackLogTransactionService.class);
        channelMockMvc = TenantControllerTestSupport.mockMvc(
                new TenantIntegrationChannelController(channelConfigService));
        callbackMockMvc = TenantControllerTestSupport.mockMvc(
                new TenantIntegrationCallbackController(callbackLogTransactionService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void listChannelsMapsFilters() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ChannelConfigView view = new ChannelConfigView(7L, ChannelType.MALL_WEBHOOK, "MALL01",
                "ak_abc", true, "{\"k\":1}", ChannelStatus.ACTIVE, now, now);
        when(channelConfigService.listChannels(ChannelType.MALL_WEBHOOK, ChannelStatus.ACTIVE))
                .thenReturn(List.of(view));

        channelMockMvc.perform(get("/api/tenant/v1/integration/channels")
                        .param("channelType", "MALL_WEBHOOK")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(TenantControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data[0].channelCode").value("MALL01"))
                .andExpect(jsonPath("$.data[0].secretConfigured").value(true))
                .andExpect(jsonPath("$.data[0].secret").doesNotExist());
        verify(channelConfigService).listChannels(ChannelType.MALL_WEBHOOK, ChannelStatus.ACTIVE);
    }

    @Test
    void listChannelsAllowsMissingFilters() throws Exception {
        when(channelConfigService.listChannels(null, null)).thenReturn(List.of());

        channelMockMvc.perform(get("/api/tenant/v1/integration/channels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        verify(channelConfigService).listChannels(null, null);
    }

    @Test
    void listChannelsRejectsUnknownChannelType() throws Exception {
        channelMockMvc.perform(get("/api/tenant/v1/integration/channels")
                        .param("channelType", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(channelConfigService, never()).listChannels(any(), any());
    }

    @Test
    void getChannelReturnsView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ChannelConfigView view = new ChannelConfigView(7L, ChannelType.PAYOUT_WECHAT, "WX01",
                "wx-app", true, null, ChannelStatus.INACTIVE, now, now);
        when(channelConfigService.getChannel(7L)).thenReturn(view);

        channelMockMvc.perform(get("/api/tenant/v1/integration/channels/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.channelType").value("PAYOUT_WECHAT"))
                .andExpect(jsonPath("$.data.status").value("INACTIVE"));
        verify(channelConfigService).getChannel(7L);
    }

    @Test
    void createChannelMapsCommandAndReturnsOneTimeSecret() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ChannelConfigView view = new ChannelConfigView(8L, ChannelType.MALL_WEBHOOK, "MALL02",
                "ak_generated", true, "{}", ChannelStatus.ACTIVE, now, now);
        when(channelConfigService.createChannel(any(CreateChannelCommand.class), eq(OPERATOR_ID)))
                .thenReturn(new ChannelSecretCreatedView(view, "plain-secret-123"));

        TenantControllerTestSupport.withLogin(OPERATOR_ID, () -> channelMockMvc.perform(
                        post("/api/tenant/v1/integration/channels")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channelType\":\"MALL_WEBHOOK\",\"channelCode\":\"MALL02\","
                                        + "\"extraConfigJson\":\"{}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.channel.id").value(8))
                .andExpect(jsonPath("$.data.plainSecret").value("plain-secret-123")));

        ArgumentCaptor<CreateChannelCommand> captor = ArgumentCaptor.forClass(CreateChannelCommand.class);
        verify(channelConfigService).createChannel(captor.capture(), eq(OPERATOR_ID));
        assertThat(captor.getValue()).isEqualTo(
                new CreateChannelCommand(ChannelType.MALL_WEBHOOK, "MALL02", null, null, "{}"));
    }

    @Test
    void createChannelRejectsMissingChannelType() throws Exception {
        channelMockMvc.perform(post("/api/tenant/v1/integration/channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channelCode\":\"MALL02\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(channelConfigService, never()).createChannel(any(), eq(OPERATOR_ID));
    }

    @Test
    void createChannelRejectsInvalidChannelCode() throws Exception {
        channelMockMvc.perform(post("/api/tenant/v1/integration/channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channelType\":\"MALL_WEBHOOK\",\"channelCode\":\"bad code!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(channelConfigService, never()).createChannel(any(), eq(OPERATOR_ID));
    }

    @Test
    void updateChannelMapsCommand() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ChannelConfigView view = new ChannelConfigView(8L, ChannelType.PAYOUT_ALIPAY, "ALI01",
                "ali-new", true, "{\"a\":1}", ChannelStatus.ACTIVE, now, now);
        when(channelConfigService.updateChannel(eq(8L), any(UpdateChannelCommand.class), eq(OPERATOR_ID)))
                .thenReturn(view);

        TenantControllerTestSupport.withLogin(OPERATOR_ID, () -> channelMockMvc.perform(
                        put("/api/tenant/v1/integration/channels/8")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"appKey\":\"ali-new\",\"secret\":\"s\",\"extraConfigJson\":\"{\\\"a\\\":1}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appKey").value("ali-new"))
                .andExpect(jsonPath("$.data.secretConfigured").value(true)));

        ArgumentCaptor<UpdateChannelCommand> captor = ArgumentCaptor.forClass(UpdateChannelCommand.class);
        verify(channelConfigService).updateChannel(eq(8L), captor.capture(), eq(OPERATOR_ID));
        assertThat(captor.getValue()).isEqualTo(new UpdateChannelCommand("ali-new", "s", "{\"a\":1}"));
    }

    @Test
    void updateChannelStatusMapsTargetStatus() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ChannelConfigView view = new ChannelConfigView(8L, ChannelType.MALL_WEBHOOK, "MALL02",
                "ak_generated", true, "{}", ChannelStatus.INACTIVE, now, now);
        when(channelConfigService.updateStatus(8L, ChannelStatus.INACTIVE, OPERATOR_ID)).thenReturn(view);

        TenantControllerTestSupport.withLogin(OPERATOR_ID, () -> channelMockMvc.perform(
                        patch("/api/tenant/v1/integration/channels/8/status")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INACTIVE")));
        verify(channelConfigService).updateStatus(8L, ChannelStatus.INACTIVE, OPERATOR_ID);
    }

    @Test
    void updateChannelStatusRejectsMissingStatus() throws Exception {
        channelMockMvc.perform(patch("/api/tenant/v1/integration/channels/8/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(channelConfigService, never()).updateStatus(anyLong(), any(), eq(OPERATOR_ID));
    }

    @Test
    void rotateSecretReturnsNewOneTimeSecret() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        ChannelConfigView view = new ChannelConfigView(8L, ChannelType.MALL_WEBHOOK, "MALL02",
                "ak_generated", true, "{}", ChannelStatus.ACTIVE, now, now);
        when(channelConfigService.rotateSecret(8L, OPERATOR_ID))
                .thenReturn(new ChannelSecretCreatedView(view, "rotated-secret-456"));

        TenantControllerTestSupport.withLogin(OPERATOR_ID, () -> channelMockMvc.perform(
                        post("/api/tenant/v1/integration/channels/8/rotate-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.plainSecret").value("rotated-secret-456"))
                .andExpect(jsonPath("$.data.channel.id").value(8)));
        verify(channelConfigService).rotateSecret(8L, OPERATOR_ID);
    }

    @Test
    void deleteChannelSoftDeletesWithOperator() throws Exception {
        TenantControllerTestSupport.withLogin(OPERATOR_ID, () -> channelMockMvc.perform(
                        delete("/api/tenant/v1/integration/channels/8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0)));
        verify(channelConfigService).deleteChannel(8L, OPERATOR_ID);
    }

    @Test
    void listCallbacksMapsQueryParams() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        CallbackLogItemView item = new CallbackLogItemView(31L, "MALL02", "evt-1",
                CallbackEventType.ORDER_PAID, CallbackProcessStatus.FAILED, "下游校验失败", createdAt, createdAt);
        CallbackLogQuery expected = new CallbackLogQuery("MALL02", CallbackEventType.ORDER_PAID,
                CallbackProcessStatus.FAILED, "evt-1",
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "createdAt", "asc", 2, 10);
        when(callbackLogTransactionService.pageCallbacks(expected))
                .thenReturn(new PageResult<>(List.of(item), 1L, 2, 10));

        callbackMockMvc.perform(get("/api/tenant/v1/integration/callbacks")
                        .param("channelCode", "MALL02")
                        .param("eventType", "ORDER_PAID")
                        .param("processStatus", "FAILED")
                        .param("eventId", "evt-1")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "createdAt")
                        .param("sortDir", "asc")
                        .param("pageNo", "2")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].eventId").value("evt-1"))
                .andExpect(jsonPath("$.data.items[0].processStatus").value("FAILED"))
                .andExpect(jsonPath("$.data.items[0].payloadJson").doesNotExist());
        verify(callbackLogTransactionService).pageCallbacks(expected);
    }

    @Test
    void listCallbacksUsesDefaultPagingWhenParamsAbsent() throws Exception {
        CallbackLogQuery expected = new CallbackLogQuery(
                null, null, null, null, null, null, null, null, 1, 20);
        when(callbackLogTransactionService.pageCallbacks(expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        callbackMockMvc.perform(get("/api/tenant/v1/integration/callbacks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageNo").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(20));
        verify(callbackLogTransactionService).pageCallbacks(expected);
    }

    @Test
    void listCallbacksRejectsInvalidParams() throws Exception {
        callbackMockMvc.perform(get("/api/tenant/v1/integration/callbacks")
                        .param("processStatus", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        callbackMockMvc.perform(get("/api/tenant/v1/integration/callbacks")
                        .param("from", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(callbackLogTransactionService, never()).pageCallbacks(any());
    }

    @Test
    void getCallbackDetailReturnsDetailView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CallbackLogDetailView detail = new CallbackLogDetailView(31L, "MALL02", "evt-1",
                CallbackEventType.ORDER_PAID, "{\"orderNo\":\"ORD1\",\"mobile\":\"138****0001\"}",
                CallbackProcessStatus.PROCESSED, null, "{\"orderId\":3001}", now, now);
        when(callbackLogTransactionService.getCallbackDetail(31L)).thenReturn(detail);

        callbackMockMvc.perform(get("/api/tenant/v1/integration/callbacks/31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(31))
                .andExpect(jsonPath("$.data.eventId").value("evt-1"))
                .andExpect(jsonPath("$.data.processStatus").value("PROCESSED"))
                .andExpect(jsonPath("$.data.resultSummaryJson").value("{\"orderId\":3001}"));
        verify(callbackLogTransactionService).getCallbackDetail(31L);
    }

    @Test
    void callbackReadOnlyEndpointRejectsWritesWith405() throws Exception {
        callbackMockMvc.perform(post("/api/tenant/v1/integration/callbacks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(40500));

        callbackMockMvc.perform(put("/api/tenant/v1/integration/callbacks/31")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(40500));

        callbackMockMvc.perform(delete("/api/tenant/v1/integration/callbacks/31"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(40500));
        verify(callbackLogTransactionService, never()).pageCallbacks(any());
    }

    @Test
    void endpointsDeclareExpectedTenantPermissions() {
        assertPermission(TenantIntegrationChannelController.class, "listChannels", "tenant:setting:read");
        assertPermission(TenantIntegrationChannelController.class, "getChannel", "tenant:setting:read");
        assertPermission(TenantIntegrationChannelController.class, "createChannel", "tenant:setting:write");
        assertPermission(TenantIntegrationChannelController.class, "updateChannel", "tenant:setting:write");
        assertPermission(TenantIntegrationChannelController.class, "updateChannelStatus", "tenant:setting:write");
        assertPermission(TenantIntegrationChannelController.class, "rotateSecret", "tenant:setting:write");
        assertPermission(TenantIntegrationChannelController.class, "deleteChannel", "tenant:setting:write");
        assertPermission(TenantIntegrationCallbackController.class, "listCallbacks", "tenant:setting:read");
        assertPermission(TenantIntegrationCallbackController.class, "getCallbackDetail", "tenant:setting:read");
    }

    private static void assertPermission(Class<?> controller, String methodName, String permission) {
        Method method = java.util.Arrays.stream(controller.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permission);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
