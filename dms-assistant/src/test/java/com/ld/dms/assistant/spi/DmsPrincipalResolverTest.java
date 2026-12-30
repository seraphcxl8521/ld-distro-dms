package com.ld.dms.assistant.spi;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DmsPrincipalResolverTest {

    private static final long TENANT_ID = 7L;
    private static final long USER_ID = 7001L;
    private static final long PLATFORM_ADMIN_ID = 1L;
    private static final long DISTRIBUTOR_ID = 9001L;

    private TenantQueryFacade tenantQueryFacade;
    private DmsPrincipalResolver resolver;

    private SaTokenContext previousContext;
    private SaTokenDao previousDao;

    @BeforeEach
    void setUp() {
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
        previousContext = SaManager.getSaTokenContext();
        previousDao = SaManager.getSaTokenDao();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        tenantQueryFacade = mock(TenantQueryFacade.class);
        resolver = new DmsPrincipalResolver(tenantQueryFacade);
        when(tenantQueryFacade.isTenantActive(TENANT_ID)).thenReturn(true);
        when(tenantQueryFacade.findTenantUserSecurity(TENANT_ID, USER_ID)).thenReturn(Optional.of(
                new TenantUserSecuritySnapshot(USER_ID, "tenant_admin", true, 1,
                        Set.of("iam:user:read", "ord:order:read"))));
    }

    @AfterEach
    void tearDown() {
        SaManager.setSaTokenContext(previousContext);
        SaManager.setSaTokenDao(previousDao);
        SaTokenContextForThreadLocalStaff.clearModelBox();
        TenantContext.clear();
    }

    @Test
    void resolvesTenantChannelFromTokenSessionWithLivePermissions() {
        String token = issueToken(() -> {
            IamStpKit.TENANT.login(USER_ID);
            IamStpKit.TENANT.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, TENANT_ID);
            return IamStpKit.TENANT.getTokenValue();
        }, null);

        PrincipalContext principal = inContext("Bearer " + token, null, () ->
                resolver.resolveCurrent().orElseThrow());

        assertThat(principal.tenantId()).isEqualTo(String.valueOf(TENANT_ID));
        assertThat(principal.userId()).isEqualTo(String.valueOf(USER_ID));
        assertThat(principal.audience()).isEqualTo(DmsPrincipalResolver.AUDIENCE_TENANT);
        assertThat(principal.authorities()).containsExactlyInAnyOrder("iam:user:read", "ord:order:read");
        assertThat(principal.resourceScopes()).isEqualTo(Map.of());
        assertThat(principal.superScope()).isFalse();
        assertThat(principal.actorType()).isEqualTo(PrincipalContext.ActorType.HUMAN);
        verify(tenantQueryFacade).isTenantActive(TENANT_ID);
        verify(tenantQueryFacade).findTenantUserSecurity(TENANT_ID, USER_ID);
    }

    @Test
    void resolvesPlatformChannelWithoutSuperScope() {
        String token = issueToken(() -> {
            IamStpKit.PLATFORM.login(PLATFORM_ADMIN_ID);
            return IamStpKit.PLATFORM.getTokenValue();
        }, null);

        PrincipalContext principal = inContext("Bearer " + token, null, () ->
                resolver.resolveCurrent().orElseThrow());

        assertThat(principal.tenantId()).isEqualTo(DmsPrincipalResolver.PLATFORM_TENANT_ID);
        assertThat(principal.tenantId()).isEqualTo("0");
        assertThat(principal.userId()).isEqualTo(String.valueOf(PLATFORM_ADMIN_ID));
        assertThat(principal.audience()).isEqualTo(DmsPrincipalResolver.AUDIENCE_PLATFORM);
        assertThat(principal.authorities()).containsExactly("PLATFORM_ADMIN");
        assertThat(principal.resourceScopes()).isEqualTo(Map.of());
        assertThat(principal.superScope()).isFalse();
        assertThat(principal.actorType()).isEqualTo(PrincipalContext.ActorType.HUMAN);
        verify(tenantQueryFacade, never()).isTenantActive(anyLong());
    }

    @Test
    void rejectsDistributorChannel() {
        String token = issueToken(() -> {
            IamStpKit.DISTRIBUTOR.login(DISTRIBUTOR_ID);
            IamStpKit.DISTRIBUTOR.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, TENANT_ID);
            return IamStpKit.DISTRIBUTOR.getTokenValue();
        }, null);

        Optional<PrincipalContext> principal = inContext("Bearer " + token, null, resolver::resolveCurrent);

        assertThat(principal).isEmpty();
        verify(tenantQueryFacade, never()).isTenantActive(anyLong());
        verify(tenantQueryFacade, never()).findTenantUserSecurity(anyLong(), anyLong());
    }

    @Test
    void rejectsAnonymousRequest() {
        assertThat(inContext(null, null, resolver::resolveCurrent)).isEmpty();
    }

    @Test
    void suspendedTenantSignalsForbiddenTenantSuspendedError() {
        when(tenantQueryFacade.isTenantActive(TENANT_ID)).thenReturn(false);
        String token = issueTenantToken();

        assertThatThrownBy(() -> inContext("Bearer " + token, null, resolver::resolveCurrent))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TENANT_SUSPENDED);
        verify(tenantQueryFacade, never()).findTenantUserSecurity(anyLong(), anyLong());
    }

    @Test
    void disabledTenantUserStillReturnsEmptySoKitRejectsWithUnauthorized() {
        when(tenantQueryFacade.findTenantUserSecurity(TENANT_ID, USER_ID)).thenReturn(Optional.of(
                new TenantUserSecuritySnapshot(USER_ID, "disabled_user", false, 2, Set.of())));
        String token = issueTenantToken();

        Optional<PrincipalContext> principal = inContext("Bearer " + token, null, resolver::resolveCurrent);

        assertThat(principal).isEmpty();
    }

    @Test
    void forgedTenantHeaderIsIgnoredForTenantAndPlatformChannels() {
        String tenantToken = issueTenantToken();
        PrincipalContext tenantPrincipal = inContext("Bearer " + tenantToken, "999", () ->
                resolver.resolveCurrent().orElseThrow());

        assertThat(tenantPrincipal.tenantId()).isEqualTo(String.valueOf(TENANT_ID));
        verify(tenantQueryFacade).isTenantActive(TENANT_ID);
        verify(tenantQueryFacade, never()).isTenantActive(999L);
        verify(tenantQueryFacade, never()).findTenantUserSecurity(eq(999L), anyLong());

        String platformToken = issueToken(() -> {
            IamStpKit.PLATFORM.login(PLATFORM_ADMIN_ID);
            return IamStpKit.PLATFORM.getTokenValue();
        }, null);
        PrincipalContext platformPrincipal = inContext("Bearer " + platformToken, "999", () ->
                resolver.resolveCurrent().orElseThrow());

        assertThat(platformPrincipal.tenantId()).isEqualTo("0");
        verify(tenantQueryFacade, never()).isTenantActive(999L);
    }

    private String issueTenantToken() {
        return issueToken(() -> {
            IamStpKit.TENANT.login(USER_ID);
            IamStpKit.TENANT.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, TENANT_ID);
            return IamStpKit.TENANT.getTokenValue();
        }, null);
    }

    private static String issueToken(java.util.function.Supplier<String> action, String bearerToken) {
        return inContext(bearerToken, null, action);
    }

    private static <T> T inContext(String bearerToken, String forgedTenantHeader, java.util.function.Supplier<T> action) {
        SaRequestForMock request = new SaRequestForMock();
        if (bearerToken != null) {
            request.headerMap.put("Authorization", bearerToken);
        }
        if (forgedTenantHeader != null) {
            request.headerMap.put("X-Tenant-Id", forgedTenantHeader);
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
