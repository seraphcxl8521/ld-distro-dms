package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.distributor.application.tenant.AdjustTierCommand;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.DistributorPageQuery;
import com.ld.dms.distributor.application.tenant.DistributorSummaryView;
import com.ld.dms.distributor.application.tenant.PlainMobileView;
import com.ld.dms.distributor.application.tenant.RejectDistributorCommand;
import com.ld.dms.distributor.application.tenant.ResetDistributorPasswordCommand;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tenant.TierChangeLogView;
import com.ld.dms.distributor.application.tenant.ReparentLogView;
import com.ld.dms.distributor.application.tree.DistributorTreeService;
import com.ld.dms.distributor.application.tree.ReparentCommand;
import com.ld.dms.distributor.application.tree.SubtreeNodeView;
import com.ld.dms.distributor.application.tree.TerminateDistributorCommand;
import com.ld.dms.distributor.domain.DistributorStatus;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantDistributorControllerTest {

    private TenantDistributorService tenantDistributorService;
    private DistributorTreeService distributorTreeService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        tenantDistributorService = mock(TenantDistributorService.class);
        distributorTreeService = mock(DistributorTreeService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(
                new TenantDistributorController(tenantDistributorService, distributorTreeService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void listDistributorsMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        DistributorSummaryView view = new DistributorSummaryView(2001L, "D2001", "INV2001",
                "138****0001", "张三", 0L, 0, 1L, 1, DistributorStatus.ACTIVE, 0, now);
        DistributorPageQuery expected = new DistributorPageQuery(new PageQuery(2, 10),
                DistributorStatus.ACTIVE, 1L, "D2001", "INV2001", "13800000001", "张");
        when(tenantDistributorService.listDistributors(expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        mockMvc.perform(get("/api/tenant/v1/distributors")
                        .param("pageNo", "2")
                        .param("pageSize", "10")
                        .param("status", "ACTIVE")
                        .param("tierId", "1")
                        .param("distributorNo", "D2001")
                        .param("inviteCode", "INV2001")
                        .param("mobile", "13800000001")
                        .param("keyword", "张"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].mobileMasked").value("138****0001"));
        verify(tenantDistributorService).listDistributors(expected);
    }

    @Test
    void listDistributorTreeMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        DistributorSummaryView view = new DistributorSummaryView(2001L, "D2001", "INV2001",
                "138****0001", "张三", 0L, 0, 1L, 1, DistributorStatus.ACTIVE, 0, now);
        DistributorPageQuery expected = new DistributorPageQuery(null,
                DistributorStatus.ACTIVE, 1L, "D2001", "INV2001", "13800000001", "张");
        when(tenantDistributorService.listDistributorTree(expected)).thenReturn(List.of(view));

        mockMvc.perform(get("/api/tenant/v1/distributors/tree")
                        .param("status", "ACTIVE")
                        .param("tierId", "1")
                        .param("distributorNo", "D2001")
                        .param("inviteCode", "INV2001")
                        .param("mobile", "13800000001")
                        .param("keyword", "张"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(2001))
                .andExpect(jsonPath("$.data[0].parentId").value(0))
                .andExpect(jsonPath("$.data[0].mobileMasked").value("138****0001"));
        verify(tenantDistributorService).listDistributorTree(expected);
    }

    @Test
    void getDistributorReturnsMaskedDetail() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        DistributorDetailView view = new DistributorDetailView(2001L, "D2001", "INV2001",
                "138****0001", "张三", 0L, "/", 0, 1L, 1, DistributorStatus.ACTIVE,
                0L, 0, 0, now, now);
        when(tenantDistributorService.getDistributor(2001L)).thenReturn(view);

        mockMvc.perform(get("/api/tenant/v1/distributors/2001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mobileMasked").value("138****0001"));
    }

    @Test
    void revealPlainMobileDelegatesWithOperatorAndIp() throws Exception {
        when(tenantDistributorService.revealPlainMobile(2001L, 10002L, "10.0.0.1"))
                .thenReturn(new PlainMobileView(2001L, "13800000001"));

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        get("/api/tenant/v1/distributors/2001/plain-mobile")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.1");
                                    return request;
                                }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mobile").value("13800000001")));
        verify(tenantDistributorService).revealPlainMobile(2001L, 10002L, "10.0.0.1");
    }

    @Test
    void createDistributorMapsCommand() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"mobile\":\"13800000002\",\"password\":\"pass-1\","
                                        + "\"nickname\":\"李四\",\"parentId\":2001,\"tierId\":1}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.2");
                                    return request;
                                }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0)));

        ArgumentCaptor<CreateDistributorCommand> captor = ArgumentCaptor.forClass(CreateDistributorCommand.class);
        verify(tenantDistributorService).createDistributor(captor.capture(), eq(10002L), eq("10.0.0.2"));
        assertThat(captor.getValue()).isEqualTo(
                new CreateDistributorCommand("13800000002", "pass-1", "李四", 2001L, 1L));
    }

    @Test
    void createDistributorRejectsInvalidMobile() throws Exception {
        mockMvc.perform(post("/api/tenant/v1/distributors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"12345\",\"password\":\"pass-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(tenantDistributorService, never()).createDistributor(any(), anyLong(), anyString());
    }

    @Test
    void approveAndRejectDelegate() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/approve")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.3");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(tenantDistributorService).approve(2001L, 10002L, "10.0.0.3");

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/reject")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"资料不完整\"}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.4");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(tenantDistributorService).reject(2001L, new RejectDistributorCommand("资料不完整"),
                10002L, "10.0.0.4");
    }

    @Test
    void rejectDistributorRejectsBlankReason() throws Exception {
        mockMvc.perform(post("/api/tenant/v1/distributors/2001/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());
        verify(tenantDistributorService, never()).reject(anyLong(), any(), anyLong(), anyString());
    }

    @Test
    void freezeUnfreezeAdjustTierDelegate() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/freeze")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"违规\"}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.5");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(tenantDistributorService).freeze(2001L, "违规", 10002L, "10.0.0.5");

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/unfreeze")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"申诉通过\"}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.6");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(tenantDistributorService).unfreeze(2001L, "申诉通过", 10002L, "10.0.0.6");

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/tier")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"targetTierId\":2,\"reason\":\"人工调级\"}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.7");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(tenantDistributorService).adjustTier(2001L, new AdjustTierCommand(2L, "人工调级"),
                10002L, "10.0.0.7");
    }

    @Test
    void adjustTierRejectsMissingTargetTier() throws Exception {
        mockMvc.perform(post("/api/tenant/v1/distributors/2001/tier")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verify(tenantDistributorService, never()).adjustTier(anyLong(), any(), anyLong(), anyString());
    }

    @Test
    void resetPasswordDelegates() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/reset-password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"newPassword\":\"reset-pass-1\"}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.8");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(tenantDistributorService).resetPassword(2001L,
                new ResetDistributorPasswordCommand("reset-pass-1"), 10002L, "10.0.0.8");
    }

    @Test
    void reparentAndTerminateDelegateToTreeService() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/reparent")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"newParentId\":0,\"reason\":\"挂根\"}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.9");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(distributorTreeService).reparent(2001L, new ReparentCommand(0L, "挂根"),
                10002L, "10.0.0.9");

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(
                        post("/api/tenant/v1/distributors/2001/terminate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"清退\",\"forceClearanceConfirmed\":true}")
                                .with(request -> {
                                    request.setRemoteAddr("10.0.0.10");
                                    return request;
                                }))
                .andExpect(status().isOk()));
        verify(distributorTreeService).terminate(2001L,
                new TerminateDistributorCommand("清退", true), 10002L, "10.0.0.10");
    }

    @Test
    void subtreeAndHistoryQueriesDelegate() throws Exception {
        when(distributorTreeService.listSubtree(2001L, 2)).thenReturn(
                List.of(new SubtreeNodeView(2002L, "D2002", "王五", "139****0002",
                        2001L, 1, 1L, 1, DistributorStatus.ACTIVE, 0)));
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(tenantDistributorService.listTierChangeLogs(2001L)).thenReturn(
                List.of(new TierChangeLogView(1L, 2001L, 1L, 2L, null, null, "人工调级", 10002L, now)));
        when(tenantDistributorService.listReparentLogs(2001L)).thenReturn(
                List.of(new ReparentLogView(1L, 2001L, 0L, 2001L, "/", "/2001/", 2, "移线", 10002L, now)));

        mockMvc.perform(get("/api/tenant/v1/distributors/2001/subtree")
                        .param("maxRelativeDepth", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(2002))
                .andExpect(jsonPath("$.data[0].mobileMasked").value("139****0002"));
        mockMvc.perform(get("/api/tenant/v1/distributors/2001/tier-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reason").value("人工调级"));
        mockMvc.perform(get("/api/tenant/v1/distributors/2001/reparent-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reason").value("移线"));
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() throws Exception {
        assertPermission("listDistributors", "distributor:read");
        assertPermission("listDistributorTree", "distributor:read");
        assertPermission("getDistributor", "distributor:read");
        assertPermission("revealPlainMobile", "distributor:read", "pii:decrypt");
        assertPermission("createDistributor", "distributor:status:write");
        assertPermission("approveDistributor", "distributor:audit");
        assertPermission("rejectDistributor", "distributor:audit");
        assertPermission("freezeDistributor", "distributor:status:write");
        assertPermission("unfreezeDistributor", "distributor:status:write");
        assertPermission("adjustTier", "distributor:tier:write");
        assertPermission("resetPassword", "distributor:status:write");
        assertPermission("reparent", "distributor:reparent");
        assertPermission("terminate", "distributor:status:write");
        assertPermission("listSubtree", "distributor:read");
        assertPermission("listTierLogs", "distributor:read");
        assertPermission("listReparentLogs", "distributor:read");
    }

    private static void assertPermission(String methodName, String... permissions) throws Exception {
        Method method = java.util.Arrays.stream(TenantDistributorController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permissions);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
