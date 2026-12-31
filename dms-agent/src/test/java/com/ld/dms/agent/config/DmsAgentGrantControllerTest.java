package com.ld.dms.agent.config;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiAuditSink;
import com.cxl.ai.copilot.core.web.ApiResponse;
import com.cxl.ai.copilot.oauth.model.OAuthClient;
import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthModels;
import com.cxl.ai.copilot.oauth.service.OAuthAuthorizationService;
import com.cxl.ai.copilot.oauth.store.OAuthClientStore;
import com.ld.dms.agent.store.DmsOAuthGrantStore;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DmsAgentGrantControllerTest {

    private final OAuthAuthorizationService authorizationService = mock(OAuthAuthorizationService.class);
    private final AiAuditSink auditSink = mock(AiAuditSink.class);
    private final PrincipalResolver principalResolver = mock(PrincipalResolver.class);
    private final DmsOAuthGrantStore grantStore = mock(DmsOAuthGrantStore.class);
    private final OAuthClientStore clientStore = mock(OAuthClientStore.class);
    private final AgentOAuthProperties properties = new AgentOAuthProperties();
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private DmsAgentGrantController controller;

    @BeforeEach
    void setUp() {
        controller = new DmsAgentGrantController(authorizationService, auditSink, principalResolver,
                properties, grantStore, clientStore);
    }

    @Test
    void ownerListsOwnGrantsWithClientNames() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(principal("11", Set.of("order:read"))));
        when(grantStore.listByOwner("1", "11")).thenReturn(List.of(grant(7L, "11", "client-a")));
        when(clientStore.findByClientIds(any())).thenReturn(List.of(client("client-a", "Agent App")));

        ApiResponse<List<OAuthModels.GrantView>> response = controller.list();

        assertThat(response.code()).isZero();
        assertThat(response.data()).hasSize(1);
        OAuthModels.GrantView view = response.data().get(0);
        assertThat(view.id()).isEqualTo(7L);
        assertThat(view.clientName()).isEqualTo("Agent App");
        assertThat(view.resourceScopes()).containsEntry("domains", List.of("order"));
        assertThat(view.createdAt()).isEqualTo("2026-12-30 10:00:00");
        verify(grantStore, never()).listByTenant(anyString());
    }

    @Test
    void adminWithReadOrWritePermissionListsWholeTenant() {
        for (String adminPermission : List.of("iam:user:read", "iam:user:write")) {
            when(principalResolver.resolveCurrent())
                    .thenReturn(Optional.of(principal("99", Set.of(adminPermission))));
            when(grantStore.listByTenant("1")).thenReturn(List.of(
                    grant(7L, "11", "client-a"), grant(8L, "12", "client-b")));
            when(clientStore.findByClientIds(any())).thenReturn(List.of(
                    client("client-a", "Agent App"), client("client-b", "Agent B")));

            ApiResponse<List<OAuthModels.GrantView>> response = controller.list();

            assertThat(response.data()).extracting(OAuthModels.GrantView::id).containsExactly(7L, 8L);
        }
        verify(grantStore, times(2)).listByTenant("1");
    }

    @Test
    void nonTenantChannelsAreRejected() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(platformPrincipal()));
        assertThatThrownBy(() -> controller.list())
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(new PrincipalContext("1", "21",
                "DISTRIBUTOR", Set.of(), Map.of(), false, PrincipalContext.ActorType.HUMAN)));
        assertThatThrownBy(() -> controller.list())
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        when(principalResolver.resolveCurrent()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.list())
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(401);

        verifyNoInteractions(grantStore, clientStore);
    }

    @Test
    void ownerCanRevokeOwnGrantAndAuditIsRecorded() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(principal("11", Set.of("order:read"))));
        when(grantStore.findById("1", 7L)).thenReturn(Optional.of(grant(7L, "11", "client-a")));
        when(clientStore.findByClientId("client-a")).thenReturn(Optional.of(client("client-a", "Agent App")));

        ApiResponse<OAuthModels.GrantView> response = controller.revoke(7L, request);

        assertThat(response.data().status()).isEqualTo("REVOKED");
        assertThat(response.data().revokedAt()).isNotNull();
        verify(grantStore).markRevoked(eq("1"), eq(7L), any(LocalDateTime.class));
        verify(auditSink).record(any(PrincipalContext.class), eq("AGENT_GRANT_REVOKED"),
                eq("OAUTH_GRANT"), eq(true), eq(0L), any());
    }

    @Test
    void adminCanRevokeAnotherUsersGrant() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(principal("99", Set.of("iam:user:write"))));
        when(grantStore.findById("1", 7L)).thenReturn(Optional.of(grant(7L, "11", "client-a")));
        when(clientStore.findByClientId("client-a")).thenReturn(Optional.of(client("client-a", "Agent App")));

        ApiResponse<OAuthModels.GrantView> response = controller.revoke(7L, request);

        assertThat(response.data().status()).isEqualTo("REVOKED");
        verify(grantStore).markRevoked(eq("1"), eq(7L), any(LocalDateTime.class));
    }

    @Test
    void nonAdminCannotRevokeAnotherUsersGrant() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(principal("11", Set.of("order:read"))));
        when(grantStore.findById("1", 7L)).thenReturn(Optional.of(grant(7L, "12", "client-a")));

        assertThatThrownBy(() -> controller.revoke(7L, request))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        verify(grantStore, never()).markRevoked(anyString(), anyLong(), any());
        verifyNoInteractions(auditSink);
    }

    @Test
    void revokeRejectsPlatformChannelAndMissingGrant() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(platformPrincipal()));
        assertThatThrownBy(() -> controller.revoke(7L, request))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(principal("11", Set.of("order:read"))));
        when(grantStore.findById("1", 7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.revoke(7L, request))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(404);
        verify(grantStore, never()).markRevoked(anyString(), anyLong(), any());
        verify(clientStore, never()).findByClientIds(anyList());
    }

    @Test
    void crossOriginRevokeIsRejected() {
        HttpServletRequest crossOrigin = mock(HttpServletRequest.class);
        when(crossOrigin.getHeader("Origin")).thenReturn("https://evil.example.com");
        when(crossOrigin.getScheme()).thenReturn("http");
        when(crossOrigin.getServerName()).thenReturn("localhost");
        when(crossOrigin.getServerPort()).thenReturn(8080);

        assertThatThrownBy(() -> controller.revoke(7L, crossOrigin))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);
        verifyNoInteractions(grantStore, clientStore, auditSink);
    }

    private PrincipalContext principal(String userId, Set<String> authorities) {
        return new PrincipalContext("1", userId, "TENANT", authorities, Map.of(), false,
                PrincipalContext.ActorType.HUMAN);
    }

    private PrincipalContext platformPrincipal() {
        return new PrincipalContext("0", "1", "PLATFORM", Set.of("PLATFORM_ADMIN"), Map.of(), true,
                PrincipalContext.ActorType.HUMAN);
    }

    private OAuthGrant grant(Long id, String userId, String clientId) {
        LocalDateTime created = LocalDateTime.of(2026, 12, 30, 10, 0);
        return new OAuthGrant(id, "1", userId, clientId, List.of("dms:l1:read"),
                Map.of("domains", List.of("order")), "hash-" + id, "ACTIVE",
                created.plusDays(30), null, null, null, created, created);
    }

    private OAuthClient client(String clientId, String name) {
        LocalDateTime created = LocalDateTime.of(2026, 12, 30, 10, 0);
        return new OAuthClient(1L, null, clientId, name, List.of("http://localhost:5173/cb"),
                List.of("dms:l1:read"), true, "ACTIVE", null, created, created);
    }
}
