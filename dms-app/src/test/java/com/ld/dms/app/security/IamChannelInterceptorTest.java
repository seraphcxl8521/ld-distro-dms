package com.ld.dms.app.security;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import cn.dev33.satoken.stp.StpLogic;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IamChannelInterceptorTest {

    private TenantQueryFacade tenantQueryFacade;
    private IamChannelInterceptor interceptor;

    @BeforeEach
    void setUp() {
        tenantQueryFacade = mock(TenantQueryFacade.class);
        interceptor = new IamChannelInterceptor(tenantQueryFacade);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void optionsPreflightIsAllowedWithoutToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/api/tenant/v1/users");

        boolean allowed = withSaContext(null, () -> preHandle(request));

        assertThat(allowed).isTrue();
        assertThat(TenantContext.getTenantId()).isNull();
        verifyNoInteractions(tenantQueryFacade);
    }

    @Test
    void loginEndpointsAreWhitelistedWithoutToken() throws Exception {
        for (String path : new String[]{
                "/api/platform/v1/auth/login",
                "/api/tenant/v1/auth/login",
                "/api/distributor/v1/auth/login",
                "/api/distributor/v1/auth/register"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", path);

            boolean allowed = withSaContext(null, () -> preHandle(request));

            assertThat(allowed).as(path).isTrue();
            assertThat(TenantContext.getTenantId()).as(path).isNull();
        }
        verifyNoInteractions(tenantQueryFacade);
    }

    @Test
    void pathsOutsideLoginWhitelistStillRequireAuthentication() {
        assertUnauthorized("/api/platform/v1/auth/me", null);
        assertUnauthorized("/api/tenant/v1/auth/change-password", null);
        assertUnauthorized("/api/tenant/v1/auth/login/extra", null);
        assertUnauthorized("/api/distributor/v1/auth/logout", null);
        assertUnauthorized("/api/distributor/v1/auth/change-password", null);
        assertUnauthorized("/api/distributor/v1/auth/register/extra", null);
        assertUnauthorized("/api/distributor/v1/portal/profile", null);
    }

    @Test
    void unmatchedPathIsPassedThroughWithoutBindingTenant() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/open/v1/orders/paid");

        boolean allowed = withSaContext(null, () -> preHandle(request));

        assertThat(allowed).isTrue();
        assertThat(TenantContext.getTenantId()).isNull();
        verifyNoInteractions(tenantQueryFacade);
    }

    @Test
    void platformChannelWithoutAnyTokenReturnsUnauthorized() {
        assertUnauthorized("/api/platform/v1/admins", null);
    }

    @Test
    void platformChannelBindsPlatformTenantWhenLoggedIn() throws Exception {
        String token = issueToken(IamStpKit.PLATFORM, 10L, null);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/platform/v1/admins");

        boolean allowed = withSaContext(token, () -> preHandle(request));

        assertThat(allowed).isTrue();
        assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.PLATFORM_TENANT_ID);
        verifyNoInteractions(tenantQueryFacade);
    }

    @Test
    void tenantTokenOnPlatformChannelReturnsForbidden() {
        String token = issueToken(IamStpKit.TENANT, 20L, 42L);
        assertForbidden("/api/platform/v1/admins", token, "跨通道无权访问平台接口");
    }

    @Test
    void distributorTokenOnPlatformChannelReturnsForbidden() {
        String token = issueToken(IamStpKit.DISTRIBUTOR, 30L, 42L);
        assertForbidden("/api/platform/v1/admins", token, "跨通道无权访问平台接口");
    }

    @Test
    void tenantChannelWithoutAnyTokenReturnsUnauthorized() {
        assertUnauthorized("/api/tenant/v1/users", null);
    }

    @Test
    void tenantChannelBindsTenantIdFromTokenSessionAndIgnoresTenantHeader() throws Exception {
        String token = issueToken(IamStpKit.TENANT, 20L, 42L);
        when(tenantQueryFacade.isTenantActive(42L)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tenant/v1/users");
        request.addHeader("X-Tenant-Id", "999");

        boolean allowed = withSaContext(token, () -> preHandle(request));

        assertThat(allowed).isTrue();
        assertThat(TenantContext.getTenantId()).isEqualTo(42L);
        verify(tenantQueryFacade).isTenantActive(42L);
        verify(tenantQueryFacade, never()).isTenantActive(999L);
    }

    @Test
    void tenantChannelRejectsPlatformAndDistributorTokensAsCrossChannel() {
        assertForbidden("/api/tenant/v1/users", issueToken(IamStpKit.PLATFORM, 10L, null),
                "跨通道无权访问租户接口");
        assertForbidden("/api/tenant/v1/users", issueToken(IamStpKit.DISTRIBUTOR, 30L, 42L),
                "跨通道无权访问租户接口");
    }

    @Test
    void tenantChannelReturnsUnauthorizedWhenTokenSessionHasNoValidTenantId() {
        assertUnauthorized("/api/tenant/v1/users", issueToken(IamStpKit.TENANT, 21L, null));
        assertUnauthorized("/api/tenant/v1/users", issueToken(IamStpKit.TENANT, 22L, 0L));
        assertUnauthorized("/api/tenant/v1/users", issueToken(IamStpKit.TENANT, 23L, -1L));
    }

    @Test
    void tenantChannelReturnsTenantSuspendedWhenTenantInactive() {
        String token = issueToken(IamStpKit.TENANT, 20L, 42L);
        when(tenantQueryFacade.isTenantActive(42L)).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tenant/v1/users");

        assertThatThrownBy(() -> withSaContext(token, () -> preHandle(request)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.TENANT_SUSPENDED));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void distributorChannelWithoutAnyTokenReturnsUnauthorized() {
        assertUnauthorized("/api/distributor/v1/profile", null);
    }

    @Test
    void distributorChannelBindsTenantIdFromTokenSessionAndIgnoresTenantHeader() throws Exception {
        String token = issueToken(IamStpKit.DISTRIBUTOR, 30L, 77L);
        when(tenantQueryFacade.isTenantActive(77L)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/distributor/v1/profile");
        request.addHeader("X-Tenant-Id", "999");

        boolean allowed = withSaContext(token, () -> preHandle(request));

        assertThat(allowed).isTrue();
        assertThat(TenantContext.getTenantId()).isEqualTo(77L);
        verify(tenantQueryFacade).isTenantActive(77L);
        verify(tenantQueryFacade, never()).isTenantActive(999L);
    }

    @Test
    void distributorChannelRejectsPlatformAndTenantTokensAsCrossChannel() {
        assertForbidden("/api/distributor/v1/profile", issueToken(IamStpKit.PLATFORM, 10L, null),
                "跨通道无权访问分销商接口");
        assertForbidden("/api/distributor/v1/profile", issueToken(IamStpKit.TENANT, 20L, 42L),
                "跨通道无权访问分销商接口");
    }

    @Test
    void distributorChannelReturnsUnauthorizedWhenTokenSessionHasNoValidTenantId() {
        assertUnauthorized("/api/distributor/v1/profile", issueToken(IamStpKit.DISTRIBUTOR, 31L, null));
        assertUnauthorized("/api/distributor/v1/profile", issueToken(IamStpKit.DISTRIBUTOR, 32L, 0L));
    }

    @Test
    void distributorChannelReturnsTenantSuspendedWhenTenantInactive() {
        String token = issueToken(IamStpKit.DISTRIBUTOR, 30L, 77L);
        when(tenantQueryFacade.isTenantActive(77L)).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/distributor/v1/profile");

        assertThatThrownBy(() -> withSaContext(token, () -> preHandle(request)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.TENANT_SUSPENDED));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void distributorChannelAllowsActiveDistributor() throws Exception {
        DistributorStatusFacade statusFacade = mock(DistributorStatusFacade.class);
        IamChannelInterceptor withStatus = interceptorWithStatus(statusFacade);
        when(tenantQueryFacade.isTenantActive(77L)).thenReturn(true);
        when(statusFacade.isActive(77L, 30L)).thenReturn(true);
        String token = issueToken(IamStpKit.DISTRIBUTOR, 30L, 77L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/distributor/v1/orders/export");

        boolean allowed = withSaContext(token, () -> preHandle(withStatus, request));

        assertThat(allowed).isTrue();
        assertThat(TenantContext.getTenantId()).isEqualTo(77L);
        verify(statusFacade).isActive(77L, 30L);
    }

    @Test
    void distributorChannelRejectsNonActiveDistributor() {
        for (String status : new String[]{"FROZEN", "TERMINATED"}) {
            DistributorStatusFacade statusFacade = mock(DistributorStatusFacade.class);
            IamChannelInterceptor withStatus = interceptorWithStatus(statusFacade);
            when(tenantQueryFacade.isTenantActive(77L)).thenReturn(true);
            when(statusFacade.isActive(77L, 30L)).thenReturn(false);
            String token = issueToken(IamStpKit.DISTRIBUTOR, 30L, 77L);
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/distributor/v1/orders/export");

            assertThatThrownBy(() -> withSaContext(token, () -> preHandle(withStatus, request)))
                    .as(status)
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.DISTRIBUTOR_NOT_ACTIVE));
            assertThat(TenantContext.getTenantId()).as(status).isNull();
        }
    }

    @Test
    void afterCompletionAlwaysClearsTenantContext() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tenant/v1/users");
        TenantContext.setTenantId(42L);

        interceptor.afterCompletion(request, new MockHttpServletResponse(), null, new IllegalStateException("boom"));

        assertThat(TenantContext.getTenantId()).isNull();
    }

    private void assertUnauthorized(String path, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        assertThatThrownBy(() -> withSaContext(token, () -> preHandle(request)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    private void assertForbidden(String path, String token, String expectedMessage) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        assertThatThrownBy(() -> withSaContext(token, () -> preHandle(request)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN);
                    assertThat(ex.getMessage()).isEqualTo(expectedMessage);
                });
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @SuppressWarnings("unchecked")
    private IamChannelInterceptor interceptorWithStatus(DistributorStatusFacade statusFacade) {
        ObjectProvider<DistributorStatusFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(statusFacade);
        return new IamChannelInterceptor(tenantQueryFacade, provider);
    }

    private boolean preHandle(MockHttpServletRequest request) {
        return preHandle(interceptor, request);
    }

    private boolean preHandle(IamChannelInterceptor target, MockHttpServletRequest request) {
        try {
            return target.preHandle(request, new MockHttpServletResponse(), null);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String issueToken(StpLogic logic, long loginId, Long tenantId) {
        return withSaContext(null, () -> {
            logic.login(loginId);
            if (tenantId != null) {
                logic.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
            }
            return logic.getTokenValue();
        });
    }

    private static <T> T withSaContext(String bearerToken, java.util.function.Supplier<T> action) {
        SaRequestForMock request = new SaRequestForMock();
        if (bearerToken != null) {
            request.headerMap.put("Authorization", "Bearer " + bearerToken);
        }
        SaTokenContextForThreadLocalStaff.setModelBox(
                request, new SaResponseForMock(), new SaStorageForMock());
        try {
            return action.get();
        } finally {
            SaTokenContextForThreadLocalStaff.clearModelBox();
        }
    }
}
