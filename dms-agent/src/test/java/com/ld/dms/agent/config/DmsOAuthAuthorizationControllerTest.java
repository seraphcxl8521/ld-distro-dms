package com.ld.dms.agent.config;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.web.ApiResponse;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthModels;
import com.cxl.ai.copilot.oauth.service.OAuthAuthorizationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DmsOAuthAuthorizationControllerTest {

    private final OAuthAuthorizationService authorizationService = mock(OAuthAuthorizationService.class);
    private final PrincipalResolver principalResolver = mock(PrincipalResolver.class);
    private DmsOAuthAuthorizationController controller;
    private final HttpServletRequest httpRequest = mock(HttpServletRequest.class);

    @BeforeEach
    void setUp() {
        controller = new DmsOAuthAuthorizationController(authorizationService, new AgentOAuthProperties(),
                principalResolver, new ObjectMapper());
    }

    @Test
    void tenantPrincipalGetsConsentContext() {
        PrincipalContext principal = tenantPrincipal();
        OAuthModels.ConsentContext context = new OAuthModels.ConsentContext("client-a", "Agent App",
                "领克 4S 店", List.of("dms:l1:read"), Map.of(), Map.of(), "state-1",
                "http://localhost:5173/cb");
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(principal));
        when(authorizationService.consentContext(principal, "client-a", "http://localhost:5173/cb",
                "dms:l1:read", "state-1")).thenReturn(context);

        ApiResponse<OAuthModels.ConsentContext> response = controller.consentContext(
                "client-a", "http://localhost:5173/cb", "dms:l1:read", "state-1");

        assertThat(response.code()).isZero();
        assertThat(response.data().workspaceName()).isEqualTo("领克 4S 店");
    }

    @Test
    void consentContextRejectsPlatformAndUnauthenticated() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(platformPrincipal()));
        assertThatThrownBy(() -> controller.consentContext("client-a", "http://localhost:5173/cb", null, null))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        when(principalResolver.resolveCurrent()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.consentContext("client-a", "http://localhost:5173/cb", null, null))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(401);

        verifyNoInteractions(authorizationService);
    }

    @Test
    void decisionRejectsDistributorAndPlatformChannels() {
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(new PrincipalContext("1", "21",
                "DISTRIBUTOR", Set.of(), Map.of(), false, PrincipalContext.ActorType.HUMAN)));
        assertThatThrownBy(() -> controller.decide(decisionRequest(), httpRequest))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(platformPrincipal()));
        assertThatThrownBy(() -> controller.decide(decisionRequest(), httpRequest))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        verifyNoInteractions(authorizationService);
    }

    @Test
    void decisionDelegatesForTenantPrincipal() {
        PrincipalContext principal = tenantPrincipal();
        OAuthModels.AuthorizeDecisionResponse decision = new OAuthModels.AuthorizeDecisionResponse(
                true, "http://localhost:5173/cb?code=abc", "abc", "state-1", null, null);
        OAuthModels.AuthorizeDecisionRequest request = decisionRequest();
        when(principalResolver.resolveCurrent()).thenReturn(Optional.of(principal));
        when(authorizationService.decide(eq(principal), any())).thenReturn(decision);

        ApiResponse<OAuthModels.AuthorizeDecisionResponse> response = controller.decide(request, httpRequest);

        assertThat(response.data().approved()).isTrue();
        verify(authorizationService).decide(principal, request);
    }

    @Test
    void crossOriginDecisionIsRejected() {
        HttpServletRequest crossOrigin = mock(HttpServletRequest.class);
        when(crossOrigin.getHeader("Origin")).thenReturn("https://evil.example.com");
        when(crossOrigin.getScheme()).thenReturn("http");
        when(crossOrigin.getServerName()).thenReturn("localhost");
        when(crossOrigin.getServerPort()).thenReturn(8080);

        assertThatThrownBy(() -> controller.decide(decisionRequest(), crossOrigin))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);
        verifyNoInteractions(authorizationService);
    }

    private OAuthModels.AuthorizeDecisionRequest decisionRequest() {
        return new OAuthModels.AuthorizeDecisionRequest("client-a", "http://localhost:5173/cb",
                "dms:l1:read", "state-1", "challenge", "S256", true, Map.of("domains", List.of("order")));
    }

    private PrincipalContext tenantPrincipal() {
        return new PrincipalContext("1", "11", "TENANT", Set.of("order:read"), Map.of(), false,
                PrincipalContext.ActorType.HUMAN);
    }

    private PrincipalContext platformPrincipal() {
        return new PrincipalContext("0", "1", "PLATFORM", Set.of("PLATFORM_ADMIN"), Map.of(), true,
                PrincipalContext.ActorType.HUMAN);
    }
}
