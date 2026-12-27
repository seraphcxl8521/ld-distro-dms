package com.ld.dms.app.controller.platform;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.tenant.application.platform.PlatformAdminView;
import com.ld.dms.tenant.application.platform.PlatformAuthService;
import com.ld.dms.tenant.application.platform.PlatformLoginResult;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlatformAuthControllerTest {

    private PlatformAuthService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(PlatformAuthService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new PlatformAuthController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        MDC.put("traceId", "trace-p1");
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
    }

    @AfterEach
    void tearDown() {
        MDC.remove("traceId");
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void loginDelegatesWithCredentialsAndReturnsTraceId() throws Exception {
        when(service.login("root", "secret", "127.0.0.1"))
                .thenReturn(new PlatformLoginResult("tok-1", 10L, "root"));

        mockMvc.perform(post("/api/platform/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"root\",\"password\":\"secret\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value("trace-p1"))
                .andExpect(jsonPath("$.data.token").value("tok-1"))
                .andExpect(jsonPath("$.data.userId").value(10))
                .andExpect(jsonPath("$.data.username").value("root"));

        verify(service).login("root", "secret", "127.0.0.1");
    }

    @Test
    void loginRejectsBlankCredentialsBeforeCallingService() throws Exception {
        mockMvc.perform(post("/api/platform/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"secret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.traceId").value("trace-p1"));

        verifyNoInteractions(service);
    }

    @Test
    void logoutUsesCurrentPlatformLoginId() throws Exception {
        IamStpKit.PLATFORM.login(15L);

        mockMvc.perform(post("/api/platform/v1/auth/logout"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value("trace-p1"));

        verify(service).logout(15L, "127.0.0.1");
        IamStpKit.PLATFORM.logout();
    }

    @Test
    void meReturnsCurrentAdmin() throws Exception {
        IamStpKit.PLATFORM.login(16L);
        when(service.currentAdmin(16L)).thenReturn(
                new PlatformAdminView(16L, "root", "138****0000", UserStatus.ACTIVE, LocalDateTime.of(2026, 1, 2, 3, 4)));

        mockMvc.perform(get("/api/platform/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(16))
                .andExpect(jsonPath("$.data.username").value("root"))
                .andExpect(jsonPath("$.data.mobileMasked").value("138****0000"))
                .andExpect(jsonPath("$.traceId").value("trace-p1"));

        IamStpKit.PLATFORM.logout();
    }

    @Test
    void changePasswordDelegatesWithCurrentLoginIdAndValidatesBody() throws Exception {
        IamStpKit.PLATFORM.login(17L);

        mockMvc.perform(post("/api/platform/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"old\",\"newPassword\":\"new-secret\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(service).changePassword(17L, "old", "new-secret", "127.0.0.1");

        mockMvc.perform(post("/api/platform/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"old\",\"newPassword\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        IamStpKit.PLATFORM.logout();
    }
}
