package com.ld.dms.agent.config;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiAuditSink;
import com.cxl.ai.copilot.core.web.ApiResponse;
import com.cxl.ai.copilot.oauth.api.AgentGrantController;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthClient;
import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.model.OAuthModels;
import com.cxl.ai.copilot.oauth.security.OriginGuard;
import com.cxl.ai.copilot.oauth.service.OAuthAuthorizationService;
import com.cxl.ai.copilot.oauth.store.OAuthClientStore;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.agent.store.DmsOAuthGrantStore;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 覆盖 kit 默认授权管理控制器：仅允许 TENANT 通道租户运营账号访问；
 * 本人可查询/撤销自己的授权，具备 iam:user:read 或 iam:user:write 的租户管理员可查询/撤销本租户全部授权。
 */
public class DmsAgentGrantController extends AgentGrantController {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String STATUS_REVOKED = "REVOKED";

    private final PrincipalResolver principalResolver;
    private final AgentOAuthProperties properties;
    private final DmsOAuthGrantStore grantStore;
    private final OAuthClientStore clientStore;
    private final AiAuditSink auditSink;

    public DmsAgentGrantController(OAuthAuthorizationService authorizationService,
                                   AiAuditSink auditSink,
                                   PrincipalResolver principalResolver,
                                   AgentOAuthProperties properties,
                                   DmsOAuthGrantStore grantStore,
                                   OAuthClientStore clientStore) {
        super(authorizationService, auditSink, principalResolver, properties);
        this.principalResolver = principalResolver;
        this.properties = properties;
        this.grantStore = grantStore;
        this.clientStore = clientStore;
        this.auditSink = auditSink;
    }

    @Override
    @GetMapping
    public ApiResponse<List<OAuthModels.GrantView>> list() {
        PrincipalContext principal = requireTenantPrincipal();
        List<OAuthGrant> grants = isAdmin(principal)
                ? grantStore.listByTenant(principal.tenantId())
                : grantStore.listByOwner(principal.tenantId(), principal.userId());
        Set<String> clientIds = grants.stream()
                .map(OAuthGrant::clientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, String> clientNames = new LinkedHashMap<>();
        for (OAuthClient client : clientStore.findByClientIds(clientIds)) {
            clientNames.put(client.clientId(), client.clientName());
        }
        List<OAuthModels.GrantView> views = new ArrayList<>();
        for (OAuthGrant grant : grants) {
            views.add(toGrantView(grant, clientNames.get(grant.clientId())));
        }
        return ApiResponse.ok(List.copyOf(views));
    }

    @Override
    @PostMapping("/{grantId}/revoke")
    public ApiResponse<OAuthModels.GrantView> revoke(@PathVariable long grantId, HttpServletRequest request) {
        OriginGuard.verifySameOrigin(properties, request);
        PrincipalContext principal = requireTenantPrincipal();
        OAuthGrant grant = grantStore.findById(principal.tenantId(), grantId)
                .orElseThrow(() -> AiException.notFound("Agent grant not found"));
        boolean owner = Objects.equals(grant.userId(), principal.userId());
        if (!owner && !isAdmin(principal)) {
            throw AiException.forbidden("Only the grant owner or administrator can revoke this grant");
        }
        String clientName = clientStore.findByClientId(grant.clientId())
                .map(OAuthClient::clientName)
                .orElse(grant.clientId());
        if (!STATUS_REVOKED.equals(grant.status())) {
            LocalDateTime now = LocalDateTime.now();
            grantStore.markRevoked(grant.tenantId(), grant.id(), now);
            grant = new OAuthGrant(grant.id(), grant.tenantId(), grant.userId(), grant.clientId(),
                    grant.scopes(), grant.resourceScopes(), grant.refreshTokenHash(), STATUS_REVOKED,
                    grant.expiresAt(), grant.lastUsedAt(), now, grant.extraJson(),
                    grant.createdAt(), now);
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("grantId", grantId);
        metadata.put("clientId", grant.clientId());
        auditSink.record(principal, "AGENT_GRANT_REVOKED", "OAUTH_GRANT", true, 0L, metadata);
        return ApiResponse.ok(toGrantView(grant, clientName));
    }

    private PrincipalContext requireTenantPrincipal() {
        PrincipalContext principal = principalResolver.resolveCurrent()
                .orElseThrow(() -> AiException.unauthorized("Unauthenticated principal"));
        if (!DmsAgentDomains.AUDIENCE_TENANT.equals(principal.audience())) {
            throw AiException.forbidden("Only tenant operator accounts can manage agent grants");
        }
        return principal;
    }

    private boolean isAdmin(PrincipalContext principal) {
        return principal.hasAuthority(DmsAgentDomains.PERMISSION_ADMIN_WRITE)
                || principal.hasAuthority(DmsAgentDomains.PERMISSION_ADMIN_READ);
    }

    private OAuthModels.GrantView toGrantView(OAuthGrant grant, String clientName) {
        return new OAuthModels.GrantView(
                grant.id() == null ? 0L : grant.id(),
                grant.clientId(),
                clientName == null ? grant.clientId() : clientName,
                grant.scopes(),
                grant.resourceScopes(),
                grant.status(),
                format(grant.createdAt()),
                format(grant.lastUsedAt()),
                format(grant.revokedAt()),
                format(grant.expiresAt()));
    }

    private String format(LocalDateTime value) {
        return value == null ? null : TIME_FORMAT.format(value);
    }
}
