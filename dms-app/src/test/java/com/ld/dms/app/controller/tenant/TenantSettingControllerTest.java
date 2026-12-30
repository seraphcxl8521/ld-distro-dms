package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.tenant.api.TenantBrandingView;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.tenant.TenantSettingService;
import com.ld.dms.tenant.application.tenant.UpdateTenantBrandingCommand;
import com.ld.dms.tenant.application.tenant.UpdateTenantSettingCommand;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantSettingControllerTest {

    private TenantSettingService tenantSettingService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        tenantSettingService = mock(TenantSettingService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(new TenantSettingController(tenantSettingService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void getCurrentSettingDelegates() throws Exception {
        when(tenantSettingService.getCurrentSetting())
                .thenReturn(new TenantSettingSnapshot(1L, false, false, 7, 2, 1000L, 0, 0L));

        mockMvc.perform(get("/api/tenant/v1/setting"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.tenantId").value(1))
                .andExpect(jsonPath("$.data.settlementWindowDays").value(7));
    }

    @Test
    void updateCurrentSettingMapsCommand() throws Exception {
        TenantSettingSnapshot snapshot = new TenantSettingSnapshot(1L, true, true, 15, 3, 500L, 100, 2000L);
        when(tenantSettingService.updateCurrentSetting(any(UpdateTenantSettingCommand.class), eq(10002L), eq("10.0.0.1")))
                .thenReturn(snapshot);

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(put("/api/tenant/v1/setting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoApproveDistributor\":true,\"selfPurchaseCommission\":true,"
                                + "\"settlementWindowDays\":15,\"maxCommissionDepth\":3,"
                                + "\"withdrawMinAmount\":500,\"withdrawFeeRateBps\":100,"
                                + "\"withdrawAutoApproveLimit\":2000}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.1");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settlementWindowDays").value(15))
                .andExpect(jsonPath("$.data.withdrawFeeRateBps").value(100)));

        ArgumentCaptor<UpdateTenantSettingCommand> captor = ArgumentCaptor.forClass(UpdateTenantSettingCommand.class);
        verify(tenantSettingService).updateCurrentSetting(captor.capture(), eq(10002L), eq("10.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(
                new UpdateTenantSettingCommand(true, true, 15, 3, 500L, 100, 2000L));
    }

    @Test
    void updateCurrentSettingRejectsMissingField() throws Exception {
        mockMvc.perform(put("/api/tenant/v1/setting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"settlementWindowDays\":7}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(tenantSettingService, never()).updateCurrentSetting(any(), anyLong(), anyString());
    }

    @Test
    void getCurrentBrandingDelegates() throws Exception {
        when(tenantSettingService.getCurrentBranding())
                .thenReturn(new TenantBrandingView(1L, "领克汽车示范4S店", "/tenant-logos/tenant-1.svg", "#0f766e"));

        mockMvc.perform(get("/api/tenant/v1/setting/branding"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.tenantName").value("领克汽车示范4S店"))
                .andExpect(jsonPath("$.data.logoUrl").value("/tenant-logos/tenant-1.svg"))
                .andExpect(jsonPath("$.data.themeColor").value("#0f766e"));
    }

    @Test
    void updateCurrentBrandingMapsCommand() throws Exception {
        TenantBrandingView view = new TenantBrandingView(1L, "新租户名称", "/logo.svg", "#b45309");
        when(tenantSettingService.updateCurrentBranding(
                any(UpdateTenantBrandingCommand.class), eq(10002L), eq("10.0.0.1")))
                .thenReturn(view);

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(put("/api/tenant/v1/setting/branding")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantName\":\"新租户名称\",\"logoUrl\":\"/logo.svg\",\"themeColor\":\"#b45309\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.1");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantName").value("新租户名称"))
                .andExpect(jsonPath("$.data.themeColor").value("#b45309")));

        ArgumentCaptor<UpdateTenantBrandingCommand> captor = ArgumentCaptor.forClass(UpdateTenantBrandingCommand.class);
        verify(tenantSettingService).updateCurrentBranding(captor.capture(), eq(10002L), eq("10.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(
                new UpdateTenantBrandingCommand("新租户名称", "/logo.svg", "#b45309"));
    }

    @Test
    void updateCurrentBrandingRejectsBlankName() throws Exception {
        mockMvc.perform(put("/api/tenant/v1/setting/branding")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantName\":\"\",\"logoUrl\":null,\"themeColor\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(tenantSettingService, never()).updateCurrentBranding(any(), anyLong(), anyString());
    }

    @Test
    void endpointsDeclareExpectedTenantPermissions() {
        assertPermission("getCurrentSetting", "tenant:setting:read");
        assertPermission("updateCurrentSetting", "tenant:setting:write");
        assertPermission("getCurrentBranding", "tenant:setting:read");
        assertPermission("updateCurrentBranding", "tenant:setting:write");
    }

    private static void assertPermission(String methodName, String permission) {
        Method method = java.util.Arrays.stream(TenantSettingController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permission);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
