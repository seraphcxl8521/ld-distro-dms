package com.ld.dms.app.controller.platform;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantDetailView;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.application.platform.UpdateTenantCommand;
import com.ld.dms.tenant.application.platform.UpdateTenantSettingCommand;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlatformTenantControllerTest {

    private PlatformTenantService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(PlatformTenantService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new PlatformTenantController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        MDC.put("traceId", "trace-t1");
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
        IamStpKit.PLATFORM.login(10L);
    }

    @AfterEach
    void tearDown() {
        IamStpKit.PLATFORM.logout();
        MDC.remove("traceId");
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void listDelegatesPagingAndFilters() throws Exception {
        when(service.listTenants(new PageQuery(1, 20), "acme", TenantStatus.ACTIVE))
                .thenReturn(new PageResult<>(List.of(view(1L, "acme")), 1L, 1, 20));

        mockMvc.perform(get("/api/platform/v1/tenants")
                        .param("keyword", "acme")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items[0].tenantCode").value("acme"))
                .andExpect(jsonPath("$.traceId").value("trace-t1"));

        verify(service).listTenants(new PageQuery(1, 20), "acme", TenantStatus.ACTIVE);
    }

    @Test
    void detailReturnsTenant() throws Exception {
        when(service.getTenantDetail(1L)).thenReturn(view(1L, "acme"));

        mockMvc.perform(get("/api/platform/v1/tenants/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.contactPhoneMasked").value("138****0000"));

        verify(service).getTenantDetail(1L);
    }

    @Test
    void createMapsRequestToCommandWithDefaultSettingWhenAbsent() throws Exception {
        when(service.createTenant(any(), eq(10L), eq("127.0.0.1")))
                .thenReturn(new TenantProvisionResult(1L, "acme", "Acme", 5L, "admin"));

        mockMvc.perform(post("/api/platform/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"acme\",\"tenantName\":\"Acme\",\"contactName\":\"Li\","
                                + "\"contactPhone\":\"13800001234\",\"adminUsername\":\"admin\","
                                + "\"adminPassword\":\"secret123\",\"adminMobile\":\"13900001234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(1))
                .andExpect(jsonPath("$.data.adminUsername").value("admin"))
                .andExpect(jsonPath("$.traceId").value("trace-t1"));

        ArgumentCaptor<CreateTenantCommand> captor = ArgumentCaptor.forClass(CreateTenantCommand.class);
        verify(service).createTenant(captor.capture(), eq(10L), eq("127.0.0.1"));
        CreateTenantCommand command = captor.getValue();
        assertThat(command.tenantCode()).isEqualTo("acme");
        assertThat(command.tenantName()).isEqualTo("Acme");
        assertThat(command.contactPhone()).isEqualTo("13800001234");
        assertThat(command.adminUsername()).isEqualTo("admin");
        assertThat(command.adminPassword()).isEqualTo("secret123");
        assertThat(command.adminMobile()).isEqualTo("13900001234");
        assertThat(command.initialSetting()).isNull();
    }

    @Test
    void createPassesInitialSettingWhenProvided() throws Exception {
        when(service.createTenant(any(), eq(10L), eq("127.0.0.1")))
                .thenReturn(new TenantProvisionResult(1L, "acme", "Acme", 5L, "admin"));

        mockMvc.perform(post("/api/platform/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"acme\",\"tenantName\":\"Acme\","
                                + "\"adminUsername\":\"admin\",\"adminPassword\":\"secret123\","
                                + "\"initialSetting\":{\"autoApproveDistributor\":true,\"selfPurchaseCommission\":false,"
                                + "\"settlementWindowDays\":15,\"maxCommissionDepth\":3,\"withdrawMinAmount\":1000,"
                                + "\"withdrawFeeRateBps\":250,\"withdrawAutoApproveLimit\":5000}}"))
                .andExpect(status().isOk());

        ArgumentCaptor<CreateTenantCommand> captor = ArgumentCaptor.forClass(CreateTenantCommand.class);
        verify(service).createTenant(captor.capture(), eq(10L), eq("127.0.0.1"));
        assertThat(captor.getValue().initialSetting()).isEqualTo(
                new TenantSettingSnapshot(0L, true, false, 15, 3, 1000L, 250, 5000L));
    }

    @Test
    void createRejectsMissingRequiredFieldsOrInvalidPhone() throws Exception {
        mockMvc.perform(post("/api/platform/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"\",\"tenantName\":\"Acme\",\"adminUsername\":\"admin\",\"adminPassword\":\"secret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(post("/api/platform/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"acme\",\"tenantName\":\"Acme\",\"adminUsername\":\"admin\","
                                + "\"adminPassword\":\"secret\",\"contactPhone\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(post("/api/platform/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"acme\",\"tenantName\":\"Acme\",\"adminUsername\":\"admin\","
                                + "\"adminPassword\":\"secret\",\"initialSetting\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        verifyNoInteractions(service);
    }

    @Test
    void updateMapsCommandAndRejectsBlankName() throws Exception {
        when(service.updateTenant(eq(1L), any(), eq(10L), eq("127.0.0.1")))
                .thenReturn(new TenantDetailView(1L, "acme", "Acme 2", TenantStatus.ACTIVE, "Li", null,
                        LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0)));

        mockMvc.perform(put("/api/platform/v1/tenants/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantName\":\"Acme 2\",\"contactName\":\"Li\",\"contactPhone\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantName").value("Acme 2"));

        ArgumentCaptor<UpdateTenantCommand> captor = ArgumentCaptor.forClass(UpdateTenantCommand.class);
        verify(service).updateTenant(eq(1L), captor.capture(), eq(10L), eq("127.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(new UpdateTenantCommand("Acme 2", "Li", ""));

        mockMvc.perform(put("/api/platform/v1/tenants/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantName\":\" \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateStatusDelegates() throws Exception {
        when(service.updateTenantStatus(1L, TenantStatus.SUSPENDED, 10L, "127.0.0.1")).thenReturn(view(1L, "acme"));

        mockMvc.perform(patch("/api/platform/v1/tenants/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1));

        verify(service).updateTenantStatus(1L, TenantStatus.SUSPENDED, 10L, "127.0.0.1");
    }

    @Test
    void getAndUpdateSettingDelegate() throws Exception {
        TenantSettingSnapshot snapshot = new TenantSettingSnapshot(1L, true, false, 7, 2, 100L, 50, 500L);
        when(service.getTenantSetting(1L)).thenReturn(snapshot);
        when(service.updateTenantSetting(eq(1L), any(), eq(10L), eq("127.0.0.1"))).thenReturn(snapshot);

        mockMvc.perform(get("/api/platform/v1/tenants/1/setting"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(1))
                .andExpect(jsonPath("$.data.settlementWindowDays").value(7));

        mockMvc.perform(put("/api/platform/v1/tenants/1/setting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoApproveDistributor\":true,\"selfPurchaseCommission\":false,"
                                + "\"settlementWindowDays\":7,\"maxCommissionDepth\":2,\"withdrawMinAmount\":100,"
                                + "\"withdrawFeeRateBps\":50,\"withdrawAutoApproveLimit\":500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.withdrawFeeRateBps").value(50));

        ArgumentCaptor<UpdateTenantSettingCommand> captor =
                ArgumentCaptor.forClass(UpdateTenantSettingCommand.class);
        verify(service).updateTenantSetting(eq(1L), captor.capture(), eq(10L), eq("127.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(
                new UpdateTenantSettingCommand(true, false, 7, 2, 100L, 50, 500L));

        mockMvc.perform(put("/api/platform/v1/tenants/1/setting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoApproveDistributor\":true}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resetPasswordDelegatesWithTenantUserAndOperator() throws Exception {
        mockMvc.perform(post("/api/platform/v1/tenants/1/admins/5/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"new-secret\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value("trace-t1"));

        verify(service).resetTenantAdminPassword(1L, 5L, "new-secret", 10L, "127.0.0.1");

        mockMvc.perform(post("/api/platform/v1/tenants/1/admins/5/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void forceKickoutReturnsKickedCount() throws Exception {
        when(service.forceKickoutTenant(1L, 10L, "127.0.0.1")).thenReturn(3);

        mockMvc.perform(post("/api/platform/v1/tenants/1/force-kickout"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kickedCount").value(3))
                .andExpect(jsonPath("$.traceId").value("trace-t1"));

        verify(service).forceKickoutTenant(1L, 10L, "127.0.0.1");
    }

    private static TenantDetailView view(long id, String code) {
        return new TenantDetailView(id, code, "Acme", TenantStatus.ACTIVE, "Li", "138****0000",
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0));
    }
}
