package com.ld.dms.agent.config;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.web.ApiResponse;
import com.cxl.ai.copilot.oauth.api.OAuthAuthorizationController;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthModels;
import com.cxl.ai.copilot.oauth.security.OriginGuard;
import com.cxl.ai.copilot.oauth.service.OAuthAuthorizationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.agent.scope.DmsAgentDomains;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 覆盖 kit 默认授权控制器：授权页上下文与授权决策仅允许 TENANT 通道租户运营账号访问，
 * 拒绝 PLATFORM / DISTRIBUTOR 通道。
 */
public class DmsOAuthAuthorizationController extends OAuthAuthorizationController {

    private final OAuthAuthorizationService authorizationService;
    private final AgentOAuthProperties properties;
    private final PrincipalResolver principalResolver;

    public DmsOAuthAuthorizationController(OAuthAuthorizationService authorizationService,
                                           AgentOAuthProperties properties,
                                           PrincipalResolver principalResolver,
                                           ObjectMapper objectMapper) {
        super(authorizationService, properties, principalResolver, objectMapper);
        this.authorizationService = authorizationService;
        this.properties = properties;
        this.principalResolver = principalResolver;
    }

    @Override
    @GetMapping("/api/agent/oauth/consent-context")
    public ApiResponse<OAuthModels.ConsentContext> consentContext(
            @RequestParam String clientId,
            @RequestParam String redirectUri,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String state) {
        return ApiResponse.ok(authorizationService.consentContext(
                requireTenantPrincipal(), clientId, redirectUri, scope, state));
    }

    @Override
    @PostMapping("/oauth/authorize/decision")
    public ApiResponse<OAuthModels.AuthorizeDecisionResponse> decide(
            @RequestBody OAuthModels.AuthorizeDecisionRequest request,
            HttpServletRequest httpRequest) {
        OriginGuard.verifySameOrigin(properties, httpRequest);
        return ApiResponse.ok(authorizationService.decide(requireTenantPrincipal(), request));
    }

    private PrincipalContext requireTenantPrincipal() {
        PrincipalContext principal = principalResolver.resolveCurrent()
                .orElseThrow(() -> AiException.unauthorized("Unauthenticated principal"));
        if (!DmsAgentDomains.AUDIENCE_TENANT.equals(principal.audience())) {
            throw AiException.forbidden("Only tenant operator accounts can authorize agent access");
        }
        return principal;
    }
}
