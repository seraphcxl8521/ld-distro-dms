package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.UpdateTierCommand;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantTierControllerTest {

    private TenantTierService tenantTierService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        tenantTierService = mock(TenantTierService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(new TenantTierController(tenantTierService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void listTiersDelegates() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(tenantTierService.listTiers()).thenReturn(List.of(
                new TierView(1L, "T1", "一级", 1, null, now, now)));

        mockMvc.perform(get("/api/tenant/v1/tiers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].tierCode").value("T1"));
    }

    @Test
    void getTierDelegates() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(tenantTierService.getTier(1L)).thenReturn(
                new TierView(1L, "T1", "一级", 1, null, now, now));

        mockMvc.perform(get("/api/tenant/v1/tiers/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tierName").value("一级"));
        verify(tenantTierService).getTier(1L);
    }

    @Test
    void createTierMapsCommand() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(tenantTierService.createTier(any(CreateTierCommand.class)))
                .thenReturn(new TierView(2L, "T2", "二级", 2, null, now, now));

        mockMvc.perform(post("/api/tenant/v1/tiers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierCode\":\"T2\",\"tierName\":\"二级\",\"tierLevel\":2,"
                                + "\"upgradeRule\":\"{\\\"minSettledSalesAmount\\\":1000}\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(2));

        ArgumentCaptor<CreateTierCommand> captor = ArgumentCaptor.forClass(CreateTierCommand.class);
        verify(tenantTierService).createTier(captor.capture());
        assertThat(captor.getValue()).isEqualTo(
                new CreateTierCommand("T2", "二级", 2, "{\"minSettledSalesAmount\":1000}"));
    }

    @Test
    void createTierRejectsMissingFields() throws Exception {
        mockMvc.perform(post("/api/tenant/v1/tiers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierCode\":\"\",\"tierLevel\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(tenantTierService, never()).createTier(any());
    }

    @Test
    void updateTierMapsCommand() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 2, 10, 0);
        when(tenantTierService.updateTier(anyLong(), any(UpdateTierCommand.class)))
                .thenReturn(new TierView(2L, "T2", "新二级", 3, null, now, now));

        mockMvc.perform(put("/api/tenant/v1/tiers/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tierCode\":\"T2\",\"tierName\":\"新二级\",\"tierLevel\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tierLevel").value(3));

        verify(tenantTierService).updateTier(2L, new UpdateTierCommand("T2", "新二级", 3, null));
    }

    @Test
    void deleteTierDelegates() throws Exception {
        mockMvc.perform(delete("/api/tenant/v1/tiers/2"))
                .andExpect(status().isOk());
        verify(tenantTierService).deleteTier(2L);
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() throws Exception {
        assertPermission("listTiers", "distributor:read");
        assertPermission("getTier", "distributor:read");
        assertPermission("createTier", "distributor:tier:write");
        assertPermission("updateTier", "distributor:tier:write");
        assertPermission("deleteTier", "distributor:tier:write");
    }

    private static void assertPermission(String methodName, String permission) throws Exception {
        Method method = java.util.Arrays.stream(TenantTierController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permission);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
