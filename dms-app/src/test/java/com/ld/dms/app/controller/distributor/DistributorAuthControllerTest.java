package com.ld.dms.app.controller.distributor;

import com.ld.dms.distributor.application.portal.DistributorAuthService;
import com.ld.dms.distributor.application.portal.DistributorChangePasswordCommand;
import com.ld.dms.distributor.application.portal.DistributorLoginCommand;
import com.ld.dms.distributor.application.portal.DistributorLoginResult;
import com.ld.dms.distributor.application.portal.DistributorRegisterCommand;
import com.ld.dms.distributor.application.portal.DistributorRegisterResult;
import com.ld.dms.distributor.domain.DistributorStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DistributorAuthControllerTest {

    private DistributorAuthService distributorAuthService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DistributorControllerTestSupport.putTraceId();
        distributorAuthService = mock(DistributorAuthService.class);
        mockMvc = DistributorControllerTestSupport.mockMvc(new DistributorAuthController(distributorAuthService));
    }

    @AfterEach
    void tearDown() {
        DistributorControllerTestSupport.clearTraceId();
    }

    @Test
    void registerDelegatesCommandAndResponsesWithTraceId() throws Exception {
        when(distributorAuthService.register(any(DistributorRegisterCommand.class), eq("10.0.0.1")))
                .thenReturn(new DistributorRegisterResult(501L, "D20260001", "INV001", DistributorStatus.PENDING));

        mockMvc.perform(post("/api/distributor/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"mobile\":\"13800138000\","
                                + "\"password\":\"pass-1\",\"nickname\":\"nick\",\"inviteCode\":\"INV000\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.1");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(DistributorControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data.distributorId").value(501))
                .andExpect(jsonPath("$.data.status").value("PENDING"));

        ArgumentCaptor<DistributorRegisterCommand> captor = ArgumentCaptor.forClass(DistributorRegisterCommand.class);
        verify(distributorAuthService).register(captor.capture(), eq("10.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(
                new DistributorRegisterCommand("DEMO_TENANT", "13800138000", "pass-1", "nick", "INV000"));
    }

    @Test
    void registerRejectsBlankFieldsWithoutCallingService() throws Exception {
        mockMvc.perform(post("/api/distributor/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"mobile\":\"\",\"password\":\"pass-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(distributorAuthService, never()).register(any(), any());
    }

    @Test
    void loginDelegatesCommandAndReturnsToken() throws Exception {
        when(distributorAuthService.login(any(DistributorLoginCommand.class), eq("10.0.0.2")))
                .thenReturn(new DistributorLoginResult("token-1", 1L, 501L, "D20260001", DistributorStatus.ACTIVE));

        mockMvc.perform(post("/api/distributor/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"mobile\":\"13800138000\",\"password\":\"pass-1\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.2");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(DistributorControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data.token").value("token-1"))
                .andExpect(jsonPath("$.data.tenantId").value(1))
                .andExpect(jsonPath("$.data.distributorId").value(501));
        verify(distributorAuthService).login(
                new DistributorLoginCommand("DEMO_TENANT", "13800138000", "pass-1"), "10.0.0.2");
    }

    @Test
    void loginRejectsBlankFieldsWithoutCallingService() throws Exception {
        mockMvc.perform(post("/api/distributor/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"mobile\":\"\",\"password\":\"pass-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(distributorAuthService, never()).login(any(), any());
    }

    @Test
    void logoutUsesCurrentLoginId() throws Exception {
        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(post("/api/distributor/v1/auth/logout"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.traceId").value(DistributorControllerTestSupport.TRACE_ID)));
        verify(distributorAuthService).logout(501L);
    }

    @Test
    void changePasswordDelegatesWithCurrentLoginId() throws Exception {
        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(post("/api/distributor/v1/auth/change-password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"oldPassword\":\"old-pass\",\"newPassword\":\"new-pass\"}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.3");
                                    return request;
                                }))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0)));
        verify(distributorAuthService).changePassword(501L,
                new DistributorChangePasswordCommand("old-pass", "new-pass"), "10.0.0.3");
    }

    @Test
    void changePasswordRejectsBlankFieldsWithoutCallingService() throws Exception {
        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(post("/api/distributor/v1/auth/change-password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"oldPassword\":\"\",\"newPassword\":\"new-pass\"}"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000)));
        verify(distributorAuthService, never()).changePassword(anyLong(), any(), any());
    }
}
