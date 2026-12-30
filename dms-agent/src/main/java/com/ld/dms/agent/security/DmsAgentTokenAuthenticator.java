package com.ld.dms.agent.security;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.security.AgentJwtTokenCodec;
import com.cxl.ai.copilot.oauth.store.OAuthGrantStore;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSummaryView;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * DMS 外部 Agent Token 秒级熔断鉴权器：
 * 验签/过期/act/scope → 租户 ACTIVE（停用抛 TENANT_SUSPENDED） → 用户 ACTIVE 且 token_version 与 JWT tv 一致 →
 * 授权 ACTIVE 未撤销未过期 → 实时注入用户当前 RBAC 权限与授权域。
 */
@Component
public class DmsAgentTokenAuthenticator implements AgentTokenAuthenticator {

    public static final String REQUIRED_SCOPE = "dms:l1:read";
    public static final String AUDIENCE_TENANT = "TENANT";
    private static final String GRANT_STATUS_ACTIVE = "ACTIVE";

    private final AgentJwtTokenCodec tokenCodec;
    private final OAuthGrantStore grantStore;
    private final TenantQueryFacade tenantQueryFacade;

    public DmsAgentTokenAuthenticator(AgentJwtTokenCodec tokenCodec,
                                      OAuthGrantStore grantStore,
                                      TenantQueryFacade tenantQueryFacade) {
        this.tokenCodec = tokenCodec;
        this.grantStore = grantStore;
        this.tenantQueryFacade = tenantQueryFacade;
    }

    @Override
    public Optional<AuthenticatedAgent> authenticate(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return Optional.empty();
        }
        String token = bearerToken.trim();
        try {
            VerifiedToken verified = verifyToken(token);
            if (verified == null) {
                return Optional.empty();
            }
            return TenantContext.runInTenant(verified.tenantId(), () -> authenticateInTenant(
                    verified.claims(), verified.tenantId(), verified.userId(), verified.tokenVersion()));
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /**
     * 宿主 MVC 拦截器使用：静态 claims 合法且租户已停用时抛 TENANT_SUSPENDED(403/40302)，
     * 其余无效凭据不拦截，交由下游鉴权入口保持 401 invalid_token 语义。
     */
    public void rejectSuspendedTenant(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return;
        }
        VerifiedToken verified;
        try {
            verified = verifyToken(bearerToken.trim());
        } catch (RuntimeException ex) {
            return;
        }
        if (verified == null) {
            return;
        }
        TenantSummaryView tenant;
        try {
            tenant = TenantContext.runInTenant(verified.tenantId(),
                    () -> tenantQueryFacade.findTenantSummary(verified.tenantId()).orElse(null));
        } catch (RuntimeException ex) {
            return;
        }
        if (tenant != null && !tenant.active()) {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
    }

    private VerifiedToken verifyToken(String token) {
        AgentJwtTokenCodec.AgentTokenClaims claims = tokenCodec.parseAndVerify(token);
        if (!AgentJwtTokenCodec.ACTOR_AGENT.equals(claims.act())
                || !claims.scopes().contains(REQUIRED_SCOPE)
                || !AUDIENCE_TENANT.equals(claims.audience())) {
            return null;
        }
        long tenantId = Long.parseLong(claims.tenantId());
        long userId = Long.parseLong(claims.userId());
        if (tenantId <= 0 || userId <= 0) {
            return null;
        }
        Long tokenVersion = DmsAgentJwtTokenCodec.extractTokenVersion(token);
        if (tokenVersion == null) {
            return null;
        }
        return new VerifiedToken(claims, tenantId, userId, tokenVersion);
    }

    private Optional<AuthenticatedAgent> authenticateInTenant(AgentJwtTokenCodec.AgentTokenClaims claims,
                                                              long tenantId, long userId,
                                                              long tokenVersion) {
        TenantSummaryView tenant = tenantQueryFacade.findTenantSummary(tenantId).orElse(null);
        if (tenant == null) {
            return Optional.empty();
        }
        if (!tenant.active()) {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
        TenantUserSecuritySnapshot user = tenantQueryFacade.findTenantUserSecurity(tenantId, userId).orElse(null);
        if (user == null || !user.active() || user.tokenVersion() != tokenVersion) {
            return Optional.empty();
        }
        OAuthGrant grant = grantStore.findById(claims.tenantId(), claims.grantId()).orElse(null);
        if (grant == null
                || !claims.userId().equals(grant.userId())
                || !claims.clientId().equals(grant.clientId())
                || !GRANT_STATUS_ACTIVE.equals(grant.status())
                || grant.revokedAt() != null
                || (grant.expiresAt() != null && !grant.expiresAt().isAfter(LocalDateTime.now()))) {
            return Optional.empty();
        }
        Map<String, Set<String>> resourceScopes = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : claims.resourceScopes().entrySet()) {
            resourceScopes.put(entry.getKey(), Set.copyOf(entry.getValue()));
        }
        PrincipalContext principal = new PrincipalContext(
                claims.tenantId(),
                claims.userId(),
                claims.audience(),
                user.permissionCodes(),
                resourceScopes,
                false,
                PrincipalContext.ActorType.AGENT);
        return Optional.of(new AuthenticatedAgent(principal, claims.clientId(),
                String.valueOf(claims.grantId())));
    }

    private record VerifiedToken(AgentJwtTokenCodec.AgentTokenClaims claims, long tenantId, long userId,
                                 long tokenVersion) {
    }
}
