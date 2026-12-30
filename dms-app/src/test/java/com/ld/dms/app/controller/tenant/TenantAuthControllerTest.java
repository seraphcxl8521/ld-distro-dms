package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.tenant.application.tenant.TenantAuthService;
import com.ld.dms.tenant.application.tenant.TenantCurrentUserView;
import com.ld.dms.tenant.application.tenant.TenantLoginResult;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantAuthControllerTest {

    private TenantAuthService tenantAuthService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        tenantAuthService = mock(TenantAuthService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(new TenantAuthController(tenantAuthService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void loginDelegatesAndReturnsTokenWithTraceId() throws Exception {
        TenantLoginResult result = new TenantLoginResult("token-1", 1L, "DEMO_TENANT", 10002L, "demo_admin",
                List.of("TENANT_ADMIN"), List.of("iam:user:read"));
        when(tenantAuthService.login("DEMO_TENANT", "demo_admin", "demo-pass", "10.0.0.1")).thenReturn(result);

        mockMvc.perform(post("/api/tenant/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"username\":\"demo_admin\",\"password\":\"demo-pass\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.1");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(TenantControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data.token").value("token-1"))
                .andExpect(jsonPath("$.data.tenantId").value(1))
                .andExpect(jsonPath("$.data.userId").value(10002));
        verify(tenantAuthService).login("DEMO_TENANT", "demo_admin", "demo-pass", "10.0.0.1");
    }

    @Test
    void loginRejectsBlankFieldsWithoutCallingService() throws Exception {
        mockMvc.perform(post("/api/tenant/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"username\":\"\",\"password\":\"demo-pass\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(tenantAuthService, never()).login(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void logoutUsesCurrentLoginIdAndClientIp() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(post("/api/tenant/v1/auth/logout")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.2");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(TenantControllerTestSupport.TRACE_ID)));
        verify(tenantAuthService).logout(10002L, "10.0.0.2");
    }

    @Test
    void meReturnsCurrentUser() throws Exception {
        TenantCurrentUserView view = new TenantCurrentUserView(1L, 10002L, "demo_admin", "138****0001",
                UserStatus.ACTIVE, List.of("TENANT_ADMIN"), List.of("iam:user:read"),
                "领克汽车", "/tenant-logos/tenant-1.svg", "#0f766e");
        when(tenantAuthService.currentUser(10002L)).thenReturn(view);

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(get("/api/tenant/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(1))
                .andExpect(jsonPath("$.data.username").value("demo_admin"))
                .andExpect(jsonPath("$.data.mobileMasked").value("138****0001"))
                .andExpect(jsonPath("$.data.roles[0]").value("TENANT_ADMIN"))
                .andExpect(jsonPath("$.data.tenantName").value("领克汽车"))
                .andExpect(jsonPath("$.data.tenantLogoUrl").value("/tenant-logos/tenant-1.svg"))
                .andExpect(jsonPath("$.data.tenantThemeColor").value("#0f766e")));
        verify(tenantAuthService).currentUser(10002L);
    }

    @Test
    void changePasswordDelegatesWithCurrentLoginId() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(post("/api/tenant/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"old-pass\",\"newPassword\":\"new-pass\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.3");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0)));
        verify(tenantAuthService).changePassword(10002L, "old-pass", "new-pass", "10.0.0.3");
    }

    @Test
    void authEndpointsDoNotDeclareTenantPermissions() {
        assertThat(TenantAuthController.class.isAnnotationPresent(SaCheckPermission.class)).isFalse();
        assertThat(IamStpKit.TYPE_TENANT).isEqualTo("tenant");
        assertThat(TraceConstants.MDC_TRACE_ID).isEqualTo("traceId");
    }
}
