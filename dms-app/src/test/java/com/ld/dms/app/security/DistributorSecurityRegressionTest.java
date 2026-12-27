package com.ld.dms.app.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;
import cn.dev33.satoken.stp.StpInterface;
import com.ld.dms.app.controller.distributor.DistributorAuthController;
import com.ld.dms.app.controller.distributor.DistributorPortalController;
import com.ld.dms.app.controller.tenant.TenantDistributorController;
import com.ld.dms.app.controller.tenant.TenantTierController;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.app.web.TraceIdFilter;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.distributor.application.portal.DistributorAuthService;
import com.ld.dms.distributor.application.portal.DistributorLoginResult;
import com.ld.dms.distributor.application.portal.DistributorPortalService;
import com.ld.dms.distributor.application.portal.DistributorProfileView;
import com.ld.dms.distributor.application.portal.DistributorRegisterResult;
import com.ld.dms.distributor.application.portal.DistributorUpgradeProgressView;
import com.ld.dms.distributor.application.tenant.PlainMobileView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tree.DistributorTreeService;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.application.DistributorAuthSessionFacadeImpl;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 分销商模块安全回归：真实 IamChannelInterceptor + SaInterceptor + GlobalExceptionHandler + TraceIdFilter，
 * 覆盖免登录白名单、三通道隔离、pii:decrypt 与权限门禁、参数校验与租户上下文清理。
 */
class DistributorSecurityRegressionTest {

    private static final long TENANT_ID = 10L;
    private static final long PLATFORM_ADMIN_ID = 1L;
    private static final long DISTRIBUTOR_ID = 9001L;
    private static final long FULL_USER_ID = 10002L;
    private static final long READ_USER_ID = 10003L;
    private static final long PII_ONLY_USER_ID = 10004L;
    private static final long NO_PERM_USER_ID = 10005L;

    private final Map<Long, List<String>> permissionsByUserId = new HashMap<>();
    private final List<Long> observedTenantIds = new ArrayList<>();

    private DistributorAuthService distributorAuthService;
    private DistributorPortalService distributorPortalService;
    private TenantDistributorService tenantDistributorService;
    private DistributorTreeService distributorTreeService;
    private TenantTierService tenantTierService;
    private TenantQueryFacade tenantQueryFacade;
    private MockMvc mockMvc;
    private final DistributorAuthSessionFacadeImpl distributorAuthSessionFacade = new DistributorAuthSessionFacadeImpl();

    private StpInterface previousStpInterface;
    private SaTokenContext previousSaTokenContext;
    private SaTokenDao previousSaTokenDao;

    @BeforeEach
    void setUp() {
        previousStpInterface = SaManager.getStpInterface();
        previousSaTokenContext = SaManager.getSaTokenContext();
        previousSaTokenDao = SaManager.getSaTokenDao();
        SaManager.setSaTokenContext(new SaTokenContextForSpringInJakartaServlet());
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        IamStpKit.registerToSaManager();
        SaManager.setStpInterface(new StpInterface() {
            @Override
            public List<String> getPermissionList(Object loginId, String loginType) {
                if (!IamStpKit.TYPE_TENANT.equals(loginType)) {
                    return List.of();
                }
                return permissionsByUserId.getOrDefault(toLong(loginId), List.of());
            }

            @Override
            public List<String> getRoleList(Object loginId, String loginType) {
                return List.of();
            }
        });

        permissionsByUserId.put(FULL_USER_ID, List.of(
                "distributor:read", "distributor:audit", "distributor:reparent",
                "distributor:tier:write", "distributor:status:write", "pii:decrypt"));
        permissionsByUserId.put(READ_USER_ID, List.of("distributor:read"));
        permissionsByUserId.put(PII_ONLY_USER_ID, List.of("pii:decrypt"));
        permissionsByUserId.put(NO_PERM_USER_ID, List.of());

        distributorAuthService = mock(DistributorAuthService.class);
        distributorPortalService = mock(DistributorPortalService.class);
        tenantDistributorService = mock(TenantDistributorService.class);
        distributorTreeService = mock(DistributorTreeService.class);
        tenantTierService = mock(TenantTierService.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        when(tenantQueryFacade.isTenantActive(TENANT_ID)).thenReturn(true);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new DistributorAuthController(distributorAuthService),
                        new DistributorPortalController(distributorPortalService),
                        new TenantDistributorController(tenantDistributorService, distributorTreeService),
                        new TenantTierController(tenantTierService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter())
                .addMappedInterceptors(new String[]{"/api/platform/**", "/api/tenant/**", "/api/distributor/**"},
                        new IamChannelInterceptor(tenantQueryFacade), new SaInterceptor())
                .build();
    }

    @AfterEach
    void tearDown() {
        SaManager.setStpInterface(previousStpInterface);
        SaManager.setSaTokenContext(previousSaTokenContext);
        SaManager.setSaTokenDao(previousSaTokenDao);
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
        MDC.remove(TraceConstants.MDC_TRACE_ID);
    }

    @Test
    void registerAndLoginAreWhitelistedWithoutToken() throws Exception {
        when(distributorAuthService.register(any(), anyString()))
                .thenReturn(new DistributorRegisterResult(501L, "DST2026000001", "INV00001", DistributorStatus.PENDING));
        when(distributorAuthService.login(any(), anyString()))
                .thenReturn(new DistributorLoginResult("dist-token-1", TENANT_ID, 501L,
                        "DST2026000001", DistributorStatus.ACTIVE));

        mockMvc.perform(post("/api/distributor/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"mobile\":\"13800138000\","
                                + "\"password\":\"pass-1\",\"nickname\":\"nick\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"));

        mockMvc.perform(post("/api/distributor/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"mobile\":\"13800138000\",\"password\":\"pass-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").value("dist-token-1"));

        // 白名单路径直达参数校验，而非被 401 拦截
        mockMvc.perform(post("/api/distributor/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"DEMO_TENANT\",\"mobile\":\"\",\"password\":\"pass-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void distributorProtectedEndpointsRequireLoginAndRejectCrossChannelTokens() throws Exception {
        String tenantToken = issueTenantToken(FULL_USER_ID, TENANT_ID);
        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);
        List<Endpoint> endpoints = List.of(
                new Endpoint(post("/api/distributor/v1/auth/logout"), null),
                new Endpoint(post("/api/distributor/v1/auth/change-password"),
                        "{\"oldPassword\":\"old-pass\",\"newPassword\":\"new-pass1\"}"),
                new Endpoint(get("/api/distributor/v1/portal/profile"), null),
                new Endpoint(get("/api/distributor/v1/portal/team/direct"), null),
                new Endpoint(get("/api/distributor/v1/portal/upgrade-progress"), null));

        for (Endpoint endpoint : endpoints) {
            mockMvc.perform(endpoint.request())
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(40100));
            mockMvc.perform(endpoint.withBearer(tenantToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300));
            mockMvc.perform(endpoint.withBearer(platformToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300));
        }
        verifyNoInteractions(distributorAuthService, distributorPortalService);

        when(distributorPortalService.getProfile(DISTRIBUTOR_ID)).thenReturn(new DistributorProfileView(
                DISTRIBUTOR_ID, "DST2026000001", "INV00001", "138****8000", "nick",
                DistributorStatus.ACTIVE, 1L, 1, 0L, 0, 0));
        when(distributorPortalService.listDirectSubordinates(eq(DISTRIBUTOR_ID), any()))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));
        when(distributorPortalService.getUpgradeProgress(DISTRIBUTOR_ID)).thenReturn(new DistributorUpgradeProgressView(
                1L, 1, "一级", 0L, 0, 0, null, null, null, null, null, null, null, null, null));

        String distributorToken = issueDistributorToken(TENANT_ID, DISTRIBUTOR_ID);
        mockMvc.perform(post("/api/distributor/v1/auth/logout")
                        .header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(get("/api/distributor/v1/portal/profile")
                        .header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.distributorId").value(DISTRIBUTOR_ID));
        mockMvc.perform(get("/api/distributor/v1/portal/team/direct")
                        .header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/distributor/v1/portal/upgrade-progress")
                        .header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.currentTierLevel").value(1));
        verify(distributorAuthService).logout(DISTRIBUTOR_ID);
        verify(distributorPortalService).getProfile(DISTRIBUTOR_ID);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void tenantEndpointsRequireTenantChannelToken() throws Exception {
        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);
        String distributorToken = issueDistributorToken(TENANT_ID, DISTRIBUTOR_ID);

        for (String path : new String[]{"/api/tenant/v1/tiers", "/api/tenant/v1/distributors"}) {
            mockMvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(40100));
            mockMvc.perform(get(path).header("Authorization", "Bearer " + platformToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300));
            mockMvc.perform(get(path).header("Authorization", "Bearer " + distributorToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300));
        }
        verifyNoInteractions(tenantTierService, tenantDistributorService);
    }

    @Test
    void plainMobileRequiresBothDistributorReadAndPiiDecrypt() throws Exception {
        String readOnlyToken = issueTenantToken(READ_USER_ID, TENANT_ID);
        String piiOnlyToken = issueTenantToken(PII_ONLY_USER_ID, TENANT_ID);
        String fullToken = issueTenantToken(FULL_USER_ID, TENANT_ID);

        mockMvc.perform(get("/api/tenant/v1/distributors/2001/plain-mobile")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/tenant/v1/distributors/2001/plain-mobile")
                        .header("Authorization", "Bearer " + piiOnlyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        verify(tenantDistributorService, never()).revealPlainMobile(anyLong(), anyLong(), anyString());

        when(tenantDistributorService.revealPlainMobile(eq(2001L), eq(FULL_USER_ID), anyString()))
                .thenReturn(new PlainMobileView(2001L, "13800000001"));
        mockMvc.perform(get("/api/tenant/v1/distributors/2001/plain-mobile")
                        .header("Authorization", "Bearer " + fullToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.mobile").value("13800000001"));
        verify(tenantDistributorService).revealPlainMobile(eq(2001L), eq(FULL_USER_ID), anyString());
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void tierAndDistributorEndpointsEnforcePermissions() throws Exception {
        String noPermToken = issueTenantToken(NO_PERM_USER_ID, TENANT_ID);
        String readOnlyToken = issueTenantToken(READ_USER_ID, TENANT_ID);
        String json = MediaType.APPLICATION_JSON_VALUE;

        List<MockHttpServletRequestBuilder> allProtected = List.of(
                get("/api/tenant/v1/tiers"),
                get("/api/tenant/v1/tiers/1"),
                post("/api/tenant/v1/tiers").contentType(json).content("{\"tierCode\":\"T2\",\"tierName\":\"二级\",\"tierLevel\":2}"),
                put("/api/tenant/v1/tiers/1").contentType(json).content("{\"tierCode\":\"T1\",\"tierName\":\"一级\",\"tierLevel\":1}"),
                delete("/api/tenant/v1/tiers/1"),
                get("/api/tenant/v1/distributors"),
                get("/api/tenant/v1/distributors/2001"),
                post("/api/tenant/v1/distributors").contentType(json).content("{\"mobile\":\"13800000002\",\"password\":\"pass-1\"}"),
                post("/api/tenant/v1/distributors/2001/approve"),
                post("/api/tenant/v1/distributors/2001/reject").contentType(json).content("{\"reason\":\"x\"}"),
                post("/api/tenant/v1/distributors/2001/freeze").contentType(json).content("{\"reason\":\"x\"}"),
                post("/api/tenant/v1/distributors/2001/unfreeze").contentType(json).content("{\"reason\":\"x\"}"),
                post("/api/tenant/v1/distributors/2001/tier").contentType(json).content("{\"targetTierId\":1}"),
                post("/api/tenant/v1/distributors/2001/reset-password").contentType(json).content("{\"newPassword\":\"ResetPass1\"}"),
                post("/api/tenant/v1/distributors/2001/reparent").contentType(json).content("{\"newParentId\":0}"),
                post("/api/tenant/v1/distributors/2001/terminate").contentType(json).content("{\"forceClearanceConfirmed\":true}"),
                get("/api/tenant/v1/distributors/2001/subtree"),
                get("/api/tenant/v1/distributors/2001/tier-logs"),
                get("/api/tenant/v1/distributors/2001/reparent-logs"));
        for (MockHttpServletRequestBuilder request : allProtected) {
            mockMvc.perform(request.header("Authorization", "Bearer " + noPermToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300));
        }
        verifyNoInteractions(tenantTierService, tenantDistributorService, distributorTreeService);

        mockMvc.perform(get("/api/tenant/v1/tiers").header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/tenant/v1/distributors").header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk());

        List<MockHttpServletRequestBuilder> writeOnly = List.of(
                post("/api/tenant/v1/tiers").contentType(json).content("{\"tierCode\":\"T2\",\"tierName\":\"二级\",\"tierLevel\":2}"),
                delete("/api/tenant/v1/tiers/1"),
                post("/api/tenant/v1/distributors").contentType(json).content("{\"mobile\":\"13800000002\",\"password\":\"pass-1\"}"),
                post("/api/tenant/v1/distributors/2001/approve"),
                post("/api/tenant/v1/distributors/2001/tier").contentType(json).content("{\"targetTierId\":1}"),
                post("/api/tenant/v1/distributors/2001/reparent").contentType(json).content("{\"newParentId\":0}"),
                post("/api/tenant/v1/distributors/2001/terminate").contentType(json).content("{\"forceClearanceConfirmed\":true}"));
        for (MockHttpServletRequestBuilder request : writeOnly) {
            mockMvc.perform(request.header("Authorization", "Bearer " + readOnlyToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300));
        }
        verify(tenantTierService, never()).createTier(any());
        verify(tenantTierService, never()).deleteTier(anyLong());
        verify(tenantDistributorService, never()).createDistributor(any(), anyLong(), anyString());
        verify(tenantDistributorService, never()).approve(anyLong(), anyLong(), anyString());
        verify(tenantDistributorService, never()).adjustTier(anyLong(), any(), anyLong(), anyString());
        verifyNoInteractions(distributorTreeService);
    }

    @Test
    void validationErrorsReturnBadRequestOnDistributorAndTierEndpoints() throws Exception {
        String fullToken = issueTenantToken(FULL_USER_ID, TENANT_ID);
        String json = MediaType.APPLICATION_JSON_VALUE;

        List<MockHttpServletRequestBuilder> invalidRequests = List.of(
                post("/api/tenant/v1/distributors").contentType(json).content("{\"mobile\":\"12345\",\"password\":\"pass-1\"}"),
                post("/api/tenant/v1/distributors/2001/reject").contentType(json).content("{\"reason\":\"\"}"),
                post("/api/tenant/v1/distributors/2001/tier").contentType(json).content("{}"),
                post("/api/tenant/v1/distributors/2001/reparent").contentType(json).content("{}"),
                post("/api/tenant/v1/distributors/2001/reset-password").contentType(json).content("{\"newPassword\":\"\"}"),
                post("/api/tenant/v1/tiers").contentType(json).content("{\"tierCode\":\"\",\"tierName\":\"x\",\"tierLevel\":0}"),
                put("/api/tenant/v1/tiers/1").contentType(json).content("{\"tierCode\":\"T1\",\"tierName\":\"x\",\"tierLevel\":0}"),
                get("/api/tenant/v1/distributors").param("status", "NOT_A_STATUS"));
        for (MockHttpServletRequestBuilder request : invalidRequests) {
            mockMvc.perform(request.header("Authorization", "Bearer " + fullToken))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40000));
        }
        verify(tenantDistributorService, never()).createDistributor(any(), anyLong(), anyString());
        verify(tenantDistributorService, never()).reject(anyLong(), any(), anyLong(), anyString());
        verify(tenantTierService, never()).createTier(any());
        verify(tenantTierService, never()).updateTier(anyLong(), any());
        verifyNoInteractions(distributorTreeService);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void forgedTenantHeaderIsIgnoredAndContextIsClearedAfterRequest() throws Exception {
        String fullToken = issueTenantToken(FULL_USER_ID, TENANT_ID);
        when(tenantTierService.listTiers()).thenAnswer(invocation -> {
            observedTenantIds.add(TenantContext.requireTenantId());
            return List.of();
        });

        mockMvc.perform(get("/api/tenant/v1/tiers")
                        .header("Authorization", "Bearer " + fullToken)
                        .header("X-Tenant-Id", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        assertThat(observedTenantIds).containsExactly(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isNull();
        verify(tenantQueryFacade).isTenantActive(TENANT_ID);
        verify(tenantQueryFacade, never()).isTenantActive(999L);
    }

    private String issueTenantToken(long userId, long tenantId) {
        return withServletContext(() -> {
            IamStpKit.TENANT.login(userId);
            IamStpKit.TENANT.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
            return IamStpKit.TENANT.getTokenValue();
        });
    }

    private String issueDistributorToken(long tenantId, long distributorId) {
        return withServletContext(() -> distributorAuthSessionFacade.issueToken(tenantId, distributorId));
    }

    private static String issuePlatformToken(long adminId) {
        return withServletContext(() -> {
            IamStpKit.PLATFORM.login(adminId);
            return IamStpKit.PLATFORM.getTokenValue();
        });
    }

    private static <T> T withServletContext(Supplier<T> action) {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest(), new MockHttpServletResponse()));
        try {
            return action.get();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    private static Long toLong(Object loginId) {
        if (loginId instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.valueOf(String.valueOf(loginId));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private record Endpoint(MockHttpServletRequestBuilder builder, String body) {
        MockHttpServletRequestBuilder request() {
            MockHttpServletRequestBuilder req = body == null ? builder : builder.contentType(MediaType.APPLICATION_JSON).content(body);
            return req;
        }

        MockHttpServletRequestBuilder withBearer(String token) {
            return request().header("Authorization", "Bearer " + token);
        }
    }
}
