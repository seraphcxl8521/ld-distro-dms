package com.ld.dms.agent.security;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.security.AgentJwtTokenCodec;
import com.cxl.ai.copilot.oauth.store.InMemoryOAuthGrantStore;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSummaryView;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DmsAgentTokenAuthenticatorTest {

    private static final String SECRET = "unit-test-token-secret-" + "0".repeat(32);
    private static final long TENANT_ID = 10L;
    private static final long USER_ID = 20L;
    private static final long GRANT_ID = 77L;
    private static final List<String> DOMAINS = List.of("distributor", "order");

    private TenantQueryFacade tenantQueryFacade;
    private InMemoryOAuthGrantStore grantStore;
    private DmsAgentJwtTokenCodec codec;
    private DmsAgentTokenAuthenticator authenticator;
    private AgentOAuthProperties properties;
    private final AtomicReference<TenantSummaryView> tenant = new AtomicReference<>();
    private final AtomicReference<TenantUserSecuritySnapshot> user = new AtomicReference<>();
    private final AtomicReference<Long> observedTenantId = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        tenantQueryFacade = mock(TenantQueryFacade.class);
        when(tenantQueryFacade.findTenantSummary(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(tenant.get()));
        when(tenantQueryFacade.findTenantUserSecurity(anyLong(), anyLong()))
                .thenAnswer(invocation -> {
                    observedTenantId.set(TenantContext.getTenantId());
                    return Optional.ofNullable(user.get());
                });
        tenant.set(new TenantSummaryView(TENANT_ID, "t-acme", "Acme", true));
        user.set(new TenantUserSecuritySnapshot(USER_ID, "alice", true, 1,
                Set.of("distributor:read", "order:read")));
        properties = new AgentOAuthProperties();
        properties.setJwtSecret(SECRET);
        properties.setAllowedScopes(List.of(DmsAgentTokenAuthenticator.REQUIRED_SCOPE));
        properties.setRequiredScope(DmsAgentTokenAuthenticator.REQUIRED_SCOPE);
        grantStore = new InMemoryOAuthGrantStore();
        LocalDateTime now = LocalDateTime.now();
        grantStore.save(new OAuthGrant(GRANT_ID, String.valueOf(TENANT_ID), String.valueOf(USER_ID),
                "client-a", List.of(DmsAgentTokenAuthenticator.REQUIRED_SCOPE),
                Map.of("domains", DOMAINS), "hash", "ACTIVE", now.plusDays(1), now, null, null, now, now));
        codec = new DmsAgentJwtTokenCodec(properties, tenantQueryFacade);
        authenticator = new DmsAgentTokenAuthenticator(codec, grantStore, tenantQueryFacade);
    }

    private String issueToken() {
        return codec.issueAccessToken(String.valueOf(TENANT_ID), String.valueOf(USER_ID),
                DmsAgentTokenAuthenticator.AUDIENCE_TENANT, "client-a", GRANT_ID,
                List.of(DmsAgentTokenAuthenticator.REQUIRED_SCOPE), Map.of("domains", DOMAINS), 3600);
    }

    @Test
    void authenticatesValidTokenAndBindsTenantContextOnlyDuringLookup() {
        Optional<AgentTokenAuthenticator.AuthenticatedAgent> result =
                authenticator.authenticate(issueToken());

        assertThat(result).isPresent();
        AgentTokenAuthenticator.AuthenticatedAgent agent = result.get();
        PrincipalContext principal = agent.principal();
        assertThat(agent.clientId()).isEqualTo("client-a");
        assertThat(agent.grantId()).isEqualTo(String.valueOf(GRANT_ID));
        assertThat(principal.tenantId()).isEqualTo(String.valueOf(TENANT_ID));
        assertThat(principal.userId()).isEqualTo(String.valueOf(USER_ID));
        assertThat(principal.audience()).isEqualTo(DmsAgentTokenAuthenticator.AUDIENCE_TENANT);
        assertThat(principal.actorType()).isEqualTo(PrincipalContext.ActorType.AGENT);
        assertThat(principal.authorities()).containsExactlyInAnyOrder("distributor:read", "order:read");
        assertThat(principal.scopeValues("domains")).containsExactlyInAnyOrderElementsOf(DOMAINS);
        assertThat(observedTenantId.get()).isEqualTo(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void rejectsSuspendedTenantWithTenantSuspendedError() {
        String token = issueToken();
        tenant.set(new TenantSummaryView(TENANT_ID, "t-acme", "Acme", false));

        assertThatThrownBy(() -> authenticator.authenticate(token))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TENANT_SUSPENDED);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void rejectSuspendedTenantSignalsOnlyValidTokensOfSuspendedTenant() {
        String token = issueToken();

        authenticator.rejectSuspendedTenant(token);
        authenticator.rejectSuspendedTenant("not-a-jwt");
        authenticator.rejectSuspendedTenant(null);

        tenant.set(null);
        authenticator.rejectSuspendedTenant(token);

        tenant.set(new TenantSummaryView(TENANT_ID, "t-acme", "Acme", false));
        assertThatThrownBy(() -> authenticator.rejectSuspendedTenant(token))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TENANT_SUSPENDED);
    }

    @Test
    void rejectsWhenUserInactive() {
        String token = issueToken();
        user.set(new TenantUserSecuritySnapshot(USER_ID, "alice", false, 1,
                Set.of("distributor:read", "order:read")));

        assertThat(authenticator.authenticate(token)).isEmpty();
    }

    @Test
    void rejectsWhenTokenVersionMismatch() {
        String token = issueToken();
        user.set(new TenantUserSecuritySnapshot(USER_ID, "alice", true, 2,
                Set.of("distributor:read", "order:read")));

        assertThat(authenticator.authenticate(token)).isEmpty();
    }

    @Test
    void rejectsWhenTokenHasNoTokenVersionClaim() {
        AgentJwtTokenCodec plainCodec = new AgentJwtTokenCodec(SECRET);
        String token = plainCodec.issueAccessToken(String.valueOf(TENANT_ID), String.valueOf(USER_ID),
                DmsAgentTokenAuthenticator.AUDIENCE_TENANT, "client-a", GRANT_ID,
                List.of(DmsAgentTokenAuthenticator.REQUIRED_SCOPE), Map.of("domains", DOMAINS), 3600);

        assertThat(DmsAgentJwtTokenCodec.extractTokenVersion(token)).isNull();
        assertThat(authenticator.authenticate(token)).isEmpty();
    }

    @Test
    void rejectsWhenGrantRevoked() {
        String token = issueToken();
        grantStore.markRevoked(String.valueOf(TENANT_ID), GRANT_ID, LocalDateTime.now());

        assertThat(authenticator.authenticate(token)).isEmpty();
    }

    @Test
    void rejectsWhenRequiredScopeMissing() {
        String token = codec.issueAccessToken(String.valueOf(TENANT_ID), String.valueOf(USER_ID),
                DmsAgentTokenAuthenticator.AUDIENCE_TENANT, "client-a", GRANT_ID,
                List.of("agent:read"), Map.of("domains", DOMAINS), 3600);

        assertThat(authenticator.authenticate(token)).isEmpty();
    }

    @Test
    void rejectsWhenNonTenantAudience() {
        String token = codec.issueAccessToken(String.valueOf(TENANT_ID), String.valueOf(USER_ID),
                "PLATFORM", "client-a", GRANT_ID,
                List.of(DmsAgentTokenAuthenticator.REQUIRED_SCOPE), Map.of("domains", DOMAINS), 3600);

        assertThat(authenticator.authenticate(token)).isEmpty();
    }

    @Test
    void issuerClaimIsIssuedAndEnforced() {
        properties.setIssuer("http://issuer-a.example");
        DmsAgentJwtTokenCodec issuerA = new DmsAgentJwtTokenCodec(properties, tenantQueryFacade);
        String token = issuerA.issueAccessToken(String.valueOf(TENANT_ID), String.valueOf(USER_ID),
                DmsAgentTokenAuthenticator.AUDIENCE_TENANT, "client-a", GRANT_ID,
                List.of(DmsAgentTokenAuthenticator.REQUIRED_SCOPE), Map.of("domains", DOMAINS), 3600);
        assertThat(issuerA.parseAndVerify(token).issuer()).isEqualTo("http://issuer-a.example");

        AgentOAuthProperties other = new AgentOAuthProperties();
        other.setJwtSecret(SECRET);
        other.setIssuer("http://issuer-b.example");
        DmsAgentJwtTokenCodec issuerB = new DmsAgentJwtTokenCodec(other, tenantQueryFacade);
        assertThatThrownBy(() -> issuerB.parseAndVerify(token))
                .isInstanceOf(com.cxl.ai.copilot.core.error.AiException.class)
                .extracting(ex -> ((com.cxl.ai.copilot.core.error.AiException) ex).getCode())
                .isEqualTo(401);
    }

    @Test
    void rejectsBlankOrInvalidToken() {
        assertThat(authenticator.authenticate(null)).isEmpty();
        assertThat(authenticator.authenticate("  ")).isEmpty();
        assertThat(authenticator.authenticate("not-a-jwt")).isEmpty();
    }

    @Test
    void trimsAuthoritiesToLatestRbacPermissions() {
        String token = issueToken();
        assertThat(authenticator.authenticate(token).orElseThrow().principal().authorities())
                .containsExactlyInAnyOrder("distributor:read", "order:read");

        user.set(new TenantUserSecuritySnapshot(USER_ID, "alice", true, 1, Set.of("order:read")));

        assertThat(authenticator.authenticate(token).orElseThrow().principal().authorities())
                .containsExactly("order:read");
    }
}
