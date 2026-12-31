package com.ld.dms.app.ai;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.EphemeralStateStore;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.autoconfigure.AgentMcpProperties;
import com.cxl.ai.copilot.mcp.gateway.AgentGatewayExceptionHandler;
import com.cxl.ai.copilot.mcp.mcp.McpStreamableHttpController;
import com.cxl.ai.copilot.oauth.api.OAuthDcrController;
import com.cxl.ai.copilot.oauth.api.OAuthDiscoveryController;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.security.AgentJwtTokenCodec;
import com.cxl.ai.copilot.oauth.service.OAuthAuthorizationService;
import com.cxl.ai.copilot.oauth.service.OAuthDcrService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.agent.api.DmsAgentToolRestController;
import com.ld.dms.agent.audit.DmsAiAuditSink;
import com.ld.dms.agent.config.DmsAgentGrantController;
import com.ld.dms.agent.config.DmsAgentOAuthConfig;
import com.ld.dms.agent.config.DmsOAuthAuthorizationController;
import com.ld.dms.agent.scope.DmsResourceScopeCatalogProvider;
import com.ld.dms.agent.scope.DmsWorkspaceMetaProvider;
import com.ld.dms.agent.security.DmsAgentJwtTokenCodec;
import com.ld.dms.agent.security.DmsAgentTenantInterceptor;
import com.ld.dms.agent.security.DmsAgentTokenAuthenticator;
import com.ld.dms.agent.security.DmsAgentToolExecutionService;
import com.ld.dms.agent.store.DmsOAuthClientStore;
import com.ld.dms.agent.store.DmsOAuthGrantStore;
import com.ld.dms.agent.store.OAuthClientEntity;
import com.ld.dms.agent.store.OAuthClientMapper;
import com.ld.dms.agent.store.OAuthGrantEntity;
import com.ld.dms.agent.store.OAuthGrantMapper;
import com.ld.dms.app.infrastructure.audit.AuditLogEntity;
import com.ld.dms.app.infrastructure.audit.AuditLogSink;
import com.ld.dms.app.infrastructure.mapper.AuditLogMapper;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.assistant.spi.DmsAiRateLimiter;
import com.ld.dms.assistant.spi.DmsEphemeralStateStore;
import com.ld.dms.assistant.spi.DmsIdGenerator;
import com.ld.dms.assistant.spi.DmsPrincipalResolver;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSummaryView;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import com.ld.dms.tenant.application.DistributorAuthSessionFacadeImpl;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 外部 Agent MCP / OAuth 协议主链路与安全红线回归：真实 DMS 适配组件 + 内存 Mapper / 审计落库桩，
 * 覆盖发现与受控 DCR、PKCE S256 授权与部分业务域裁剪、MCP 与 REST 双入口、跨租户隔离、
 * 非租户通道拒绝、授权撤销 / token_version 改密 / 停用账号 / 停用租户秒级熔断、
 * PII 脱敏与 cmn_audit_log（channel='agent'）记录。
 */
class AgentMcpOAuthSecurityTest {

    private static final String SCOPE = "dms:l1:read";
    private static final String REDIRECT_URI = "http://127.0.0.1:45678/callback";
    private static final String JWT_SECRET = "test-only-jwt-secret-for-agent-oauth-unit-tests";
    private static final long TENANT_A_ID = 10L;
    private static final long TENANT_B_ID = 20L;
    private static final long TENANT_A_USER_ID = 1001L;
    private static final long TENANT_B_USER_ID = 2001L;
    private static final long PLATFORM_ADMIN_ID = 1L;
    private static final long DISTRIBUTOR_ID = 9001L;
    private static final Set<String> ALL_TENANT_PERMISSIONS = Set.of(
            TenantPermission.DISTRIBUTOR_READ.code(),
            TenantPermission.ORDER_READ.code(),
            TenantPermission.COMMISSION_RULE_READ.code(),
            TenantPermission.COMMISSION_RECORD_READ.code(),
            TenantPermission.SETTLEMENT_READ.code(),
            TenantPermission.TENANT_SETTING_READ.code(),
            TenantPermission.IAM_USER_READ.code(),
            TenantPermission.IAM_USER_WRITE.code());

    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final Map<Long, TenantSummaryView> tenants = new ConcurrentHashMap<>();
    private final Map<String, TenantUserSecuritySnapshot> users = new ConcurrentHashMap<>();
    private final List<Long> observedTenantIds = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, OAuthClientEntity> clientRows = new ConcurrentHashMap<>();
    private final Map<Long, OAuthGrantEntity> grantRows = new ConcurrentHashMap<>();
    private final List<AuditLogEntity> auditRows = Collections.synchronizedList(new ArrayList<>());

    private TenantQueryFacade tenantQueryFacade;
    private AgentOAuthProperties oauthProperties;
    private AgentMcpProperties mcpProperties;
    private DmsOAuthGrantStore grantStore;
    private DmsAgentJwtTokenCodec tokenCodec;
    private MockMvc mockMvc;
    private SaTokenContext previousSaTokenContext;
    private SaTokenDao previousSaTokenDao;

    @BeforeEach
    void setUp() {
        previousSaTokenContext = SaManager.getSaTokenContext();
        previousSaTokenDao = SaManager.getSaTokenDao();
        SaManager.setSaTokenContext(new SaTokenContextForSpringInJakartaServlet());
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        IamStpKit.registerToSaManager();

        tenants.put(TENANT_A_ID, new TenantSummaryView(TENANT_A_ID, "t-a", "Tenant A", true));
        tenants.put(TENANT_B_ID, new TenantSummaryView(TENANT_B_ID, "t-b", "Tenant B", true));
        updateUser(TENANT_A_ID, TENANT_A_USER_ID, true, 1, ALL_TENANT_PERMISSIONS);
        updateUser(TENANT_B_ID, TENANT_B_USER_ID, true, 1, ALL_TENANT_PERMISSIONS);

        tenantQueryFacade = mock(TenantQueryFacade.class);
        when(tenantQueryFacade.isTenantActive(anyLong())).thenAnswer(inv -> {
            TenantSummaryView tenant = tenants.get(((Number) inv.getArgument(0)).longValue());
            return tenant != null && tenant.active();
        });
        when(tenantQueryFacade.findTenantSummary(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(tenants.get(((Number) inv.getArgument(0)).longValue())));
        when(tenantQueryFacade.findTenantUserSecurity(anyLong(), anyLong())).thenAnswer(inv -> {
            long tenantId = ((Number) inv.getArgument(0)).longValue();
            long userId = ((Number) inv.getArgument(1)).longValue();
            observedTenantIds.add(TenantContext.getTenantId());
            return Optional.ofNullable(users.get(tenantId + ":" + userId));
        });

        OAuthClientMapper clientMapper = mock(OAuthClientMapper.class);
        OAuthGrantMapper grantMapper = mock(OAuthGrantMapper.class);
        stubMappers(clientMapper, grantMapper);

        oauthProperties = new AgentOAuthProperties();
        oauthProperties.setIssuer("http://localhost:8080");
        oauthProperties.setJwtSecret(JWT_SECRET);
        oauthProperties.setAllowedScopes(List.of(SCOPE));
        oauthProperties.setRequiredScope(SCOPE);
        oauthProperties.setAllowedRedirectHosts(List.of("agent.example.com"));
        DmsAgentOAuthConfig oauthConfig = new DmsAgentOAuthConfig(oauthProperties);
        Jackson2ObjectMapperBuilder mapperBuilder = Jackson2ObjectMapperBuilder.json();
        oauthConfig.grantViewIdStringCustomizer().customize(mapperBuilder);
        objectMapper = mapperBuilder.build();

        DmsOAuthClientStore clientStore = new DmsOAuthClientStore(clientMapper, objectMapper);
        grantStore = new DmsOAuthGrantStore(grantMapper, objectMapper);

        AuditLogMapper auditLogMapper = mock(AuditLogMapper.class);
        when(auditLogMapper.insert(any(AuditLogEntity.class))).thenAnswer(inv -> {
            auditRows.add(inv.getArgument(0));
            return 1;
        });
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        SecurityAuditLogger.setSink(new AuditLogSink(auditLogMapper, transactionManager));

        tokenCodec = new DmsAgentJwtTokenCodec(oauthProperties, tenantQueryFacade);
        PiiSanitizer piiSanitizer = new PiiSanitizer(objectMapper);
        AiRateLimiter rateLimiter = new DmsAiRateLimiter(null);
        EphemeralStateStore stateStore = new DmsEphemeralStateStore(null);
        DmsIdGenerator idGenerator = new DmsIdGenerator();
        DmsAiAuditSink auditSink = new DmsAiAuditSink(piiSanitizer);
        PrincipalResolver principalResolver = new DmsPrincipalResolver(tenantQueryFacade);

        OAuthAuthorizationService authorizationService = new OAuthAuthorizationService(
                oauthProperties, clientStore, grantStore, stateStore,
                new DmsResourceScopeCatalogProvider(), new DmsWorkspaceMetaProvider(tenantQueryFacade),
                tokenCodec, idGenerator, objectMapper);
        OAuthDcrService dcrService = new OAuthDcrService(oauthProperties, clientStore, idGenerator);
        OAuthDiscoveryController discoveryController = new OAuthDiscoveryController(oauthProperties);
        DmsOAuthAuthorizationController oauthController = new DmsOAuthAuthorizationController(
                authorizationService, oauthProperties, principalResolver, objectMapper);
        OAuthDcrController dcrController = new OAuthDcrController(dcrService, oauthProperties, rateLimiter);
        DmsAgentGrantController grantController = new DmsAgentGrantController(
                authorizationService, auditSink, principalResolver, oauthProperties, grantStore, clientStore);

        mcpProperties = new AgentMcpProperties();
        mcpProperties.setServerName("ld-distro-dms");
        mcpProperties.setServerVersion("1.0.0");
        AiToolRegistry toolRegistry = new AiToolRegistry(List.of(
                new ProbeTenantTool(), new ProbeContactsTool()));
        DmsAgentToolExecutionService executionService = new DmsAgentToolExecutionService(
                mcpProperties, toolRegistry, piiSanitizer, rateLimiter, auditSink, objectMapper,
                (tenantId, grantId) -> {
                    try {
                        grantStore.touchLastUsed(tenantId, Long.parseLong(grantId), LocalDateTime.now());
                    } catch (NumberFormatException ignored) {
                        // 非法 grantId 忽略
                    }
                });
        DmsAgentTokenAuthenticator authenticator = new DmsAgentTokenAuthenticator(
                tokenCodec, grantStore, tenantQueryFacade);
        McpStreamableHttpController mcpController = new McpStreamableHttpController(
                executionService, mcpProperties, objectMapper, authenticator);
        DmsAgentToolRestController toolRestController = new DmsAgentToolRestController(
                authenticator, executionService, mcpProperties);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        discoveryController, oauthController, dcrController, grantController,
                        mcpController, toolRestController)
                // 宿主 GlobalExceptionHandler 先于 kit Advice 注册，复现真实运行期双 Advice 竞争
                .setControllerAdvice(new GlobalExceptionHandler(), new AgentGatewayExceptionHandler())
                .setMessageConverters(new StringHttpMessageConverter(StandardCharsets.UTF_8),
                        new MappingJackson2HttpMessageConverter(objectMapper))
                .addMappedInterceptors(new String[]{"/mcp", "/mcp/**", "/api/agent/tools/**"},
                        new DmsAgentTenantInterceptor(authenticator))
                .addPlaceholderValue("cxl.ai.mcp.path", "/mcp")
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityAuditLogger.clearSink();
        SaManager.setSaTokenContext(previousSaTokenContext);
        SaManager.setSaTokenDao(previousSaTokenDao);
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void discoveryDcrAuthorizationPkceMcpAndRestMainFlow() throws Exception {
        mockMvc.perform(get("/.well-known/oauth-protected-resource"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource", endsWith("/mcp")))
                .andExpect(jsonPath("$.authorization_servers[0]").value("http://localhost:8080"))
                .andExpect(jsonPath("$.scopes_supported", hasItem(SCOPE)))
                .andExpect(jsonPath("$.bearer_methods_supported", hasItem("header")));
        mockMvc.perform(get("/.well-known/oauth-authorization-server"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value("http://localhost:8080"))
                .andExpect(jsonPath("$.authorization_endpoint", endsWith("/oauth/authorize")))
                .andExpect(jsonPath("$.token_endpoint", endsWith("/oauth/token")))
                .andExpect(jsonPath("$.revocation_endpoint", endsWith("/oauth/revoke")))
                .andExpect(jsonPath("$.registration_endpoint", endsWith("/oauth/register")))
                .andExpect(jsonPath("$.response_types_supported", hasItem("code")))
                .andExpect(jsonPath("$.grant_types_supported", hasItem("authorization_code")))
                .andExpect(jsonPath("$.grant_types_supported", hasItem("refresh_token")))
                .andExpect(jsonPath("$.code_challenge_methods_supported", hasItem("S256")))
                .andExpect(jsonPath("$.scopes_supported", hasItem(SCOPE)));

        String clientId = registerClient("dms-it-client", REDIRECT_URI);
        mockMvc.perform(post("/oauth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dcrPayload("whitelisted-client", "https://agent.example.com/callback")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.client_id", startsWith("dcr_")));
        mockMvc.perform(post("/oauth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dcrPayload("evil-client", "https://evil.example.com/callback")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_redirect_uri"));
        mockMvc.perform(post("/oauth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dcrPayload("http-client", "http://agent.example.com/callback")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_redirect_uri"));

        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        String verifier = "it-pkce-verifier-" + UUID.randomUUID() + "-abcdefghijklmnopqrstuvwxyz";
        String challenge = s256(verifier);

        mockMvc.perform(get("/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", clientId)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("scope", SCOPE)
                        .param("state", "state-1")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", allOf(
                        startsWith("/oauth/consent?"),
                        containsString("client_id=" + clientId),
                        containsString("code_challenge_method=S256"),
                        containsString("state=state-1"))));
        mockMvc.perform(get("/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", clientId)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("scope", SCOPE)
                        .param("state", "state-1")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "plain"))
                .andExpect(status().isBadRequest());

        JsonNode consent = data(get("/api/agent/oauth/consent-context")
                .header("Authorization", "Bearer " + humanToken)
                .param("clientId", clientId)
                .param("redirectUri", REDIRECT_URI)
                .param("scope", SCOPE)
                .param("state", "state-1"));
        assertThat(consent.path("clientName").asText()).isEqualTo("dms-it-client");
        assertThat(consent.path("workspaceName").asText()).isEqualTo("Tenant A");
        assertThat(consent.path("scopes").toString()).contains(SCOPE);
        assertThat(consent.path("resourceScopeOptions").path("domains").findValuesAsText("value"))
                .containsExactly("distributor", "order", "commission", "settlement", "system");

        mockMvc.perform(post("/oauth/authorize/decision")
                        .header("Authorization", "Bearer " + humanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionPayload(clientId, REDIRECT_URI, "state-x", challenge,
                                Map.of("domains", List.of("pii")))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        String rejectedCode = approve(humanToken, clientId, REDIRECT_URI, "state-bad", challenge,
                Map.of("domains", List.of("order", "settlement")));
        mockMvc.perform(post("/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", rejectedCode)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("client_id", clientId)
                        .param("code_verifier", verifier + "-wrong"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));

        String code = approve(humanToken, clientId, REDIRECT_URI, "state-ok", challenge,
                Map.of("domains", List.of("order", "settlement")));
        JsonNode tokens = tokenForm(Map.of(
                "grant_type", "authorization_code",
                "code", code,
                "redirect_uri", REDIRECT_URI,
                "client_id", clientId,
                "code_verifier", verifier));
        assertThat(tokens.path("token_type").asText()).isEqualTo("Bearer");
        assertThat(tokens.path("scope").asText()).isEqualTo(SCOPE);
        assertThat(tokens.path("expires_in").asLong()).isGreaterThan(0L);
        String accessToken = tokens.path("access_token").asText();
        String refreshToken = tokens.path("refresh_token").asText();
        AgentJwtTokenCodec.AgentTokenClaims claims = tokenCodec.parseAndVerify(accessToken);
        assertThat(claims.act()).isEqualTo(AgentJwtTokenCodec.ACTOR_AGENT);
        assertThat(claims.tenantId()).isEqualTo("10");
        assertThat(claims.userId()).isEqualTo("1001");
        assertThat(claims.clientId()).isEqualTo(clientId);
        assertThat(claims.scopes()).containsExactly(SCOPE);
        assertThat(claims.resourceScopes().get("domains")).containsExactly("order", "settlement");
        assertThat(DmsAgentJwtTokenCodec.extractTokenVersion(accessToken)).isEqualTo(1L);
        OAuthGrant savedGrant = grantStore.findById("10", claims.grantId()).orElseThrow();
        assertThat(savedGrant.status()).isEqualTo("ACTIVE");
        assertThat(savedGrant.refreshTokenHash()).hasSize(64).isNotEqualTo(refreshToken);

        mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("resource_metadata=")))
                .andExpect(jsonPath("$.error").value("invalid_token"));

        JsonNode init = rpcJson(accessToken, """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{
                  "protocolVersion":"2025-03-26","capabilities":{},
                  "clientInfo":{"name":"it-client","version":"1.0"}}}
                """);
        assertThat(init.path("result").path("serverInfo").path("name").asText()).isEqualTo("ld-distro-dms");
        assertThat(init.path("result").path("protocolVersion").asText()).isEqualTo("2025-03-26");
        mockMvc.perform(mcpRequest(accessToken, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"))
                .andExpect(status().isAccepted());

        JsonNode toolsList = rpcJson(accessToken, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        List<String> toolNames = toolsList.path("result").path("tools").findValuesAsText("name");
        assertThat(toolNames).containsExactlyInAnyOrder("dms_probe_tenant", "dms_probe_contacts");
        assertThat(toolNames).noneMatch(name -> name.toLowerCase().contains("decrypt"));

        JsonNode toolResult = callTool(accessToken, "dms_probe_tenant", "{}");
        assertThat(toolResult.path("isError").asBoolean()).isFalse();
        JsonNode payload = toolPayload(toolResult);
        assertThat(payload.path("success").asBoolean()).isTrue();
        assertThat(payload.path("data").path("tenantId").asLong()).isEqualTo(TENANT_A_ID);
        assertThat(textValues(payload.path("data").path("domains")))
                .containsExactlyInAnyOrder("order", "settlement");
        assertThat(grantStore.findById("10", claims.grantId()).orElseThrow().lastUsedAt()).isNotNull();

        mockMvc.perform(post("/api/agent/tools/dms_probe_tenant")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.success").value(true))
                .andExpect(jsonPath("$.data.data.tenantId").value(TENANT_A_ID));
        mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].riskLevel").value("L1_READ"));
        mockMvc.perform(get("/api/agent/tools"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("resource_metadata=")))
                .andExpect(jsonPath("$.error").value("invalid_token"));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void toolCallsMaskPiiAndWriteAgentChannelAuditToCmnAuditLog() throws Exception {
        String clientId = registerClient("dms-it-pii", REDIRECT_URI);
        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        IssuedTokens tokens = issueTokens(humanToken, clientId, REDIRECT_URI, List.of("order", "settlement"));

        JsonNode toolResult = callTool(tokens.accessToken(), "dms_probe_contacts",
                "{\"mobile\":\"13800138000\",\"echo\":\"回电 13912345678\"}");
        assertThat(toolResult.path("isError").asBoolean()).isFalse();
        String responseText = toolResult.path("content").get(0).path("text").asText();
        assertThat(responseText)
                .doesNotContain("13800138000", "13912345678", "110101199001011234")
                .contains("138****8000", "139****5678", "1101**********1234");
        JsonNode payload = toolPayload(toolResult);
        assertThat(payload.path("data").path("tenantId").asLong()).isEqualTo(TENANT_A_ID);
        assertThat(payload.path("data").path("mobile").asText()).isEqualTo("138****8000");
        assertThat(payload.path("data").path("idCard").asText()).isEqualTo("1101**********1234");
        assertThat(payload.path("data").path("argEcho").asText()).isEqualTo("回电 139****5678");

        AuditLogEntity audit = auditRows.stream()
                .filter(entity -> "AGENT_TOOL_DMS_PROBE_CONTACTS".equals(entity.getAction()))
                .findFirst()
                .orElseThrow();
        assertThat(audit.getChannel()).isEqualTo("agent");
        assertThat(audit.getTenantId()).isEqualTo(TENANT_A_ID);
        assertThat(audit.getOperatorId()).isEqualTo(TENANT_A_USER_ID);
        assertThat(audit.getTargetType()).isEqualTo("AGENT_TOOL");
        assertThat(audit.getResult()).isEqualTo("SUCCESS");
        assertThat(audit.getDetail())
                .contains("clientId=" + clientId)
                .contains("138****8000")
                .doesNotContain("13800138000", "13912345678", "110101199001011234");
        assertThat(grantStore.findById("10", tokens.grantId()).orElseThrow().lastUsedAt()).isNotNull();
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void crossTenantIsolationAndNonTenantChannelsCannotEnterOauthEndpoints() throws Exception {
        String clientId = registerClient("dms-it-isolation", REDIRECT_URI);
        String humanA = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        String humanB = issueTenantToken(TENANT_B_USER_ID, TENANT_B_ID);
        IssuedTokens tokensA = issueTokens(humanA, clientId, REDIRECT_URI, List.of("order"));
        IssuedTokens tokensB = issueTokens(humanB, clientId, REDIRECT_URI, List.of("order"));

        observedTenantIds.clear();
        JsonNode dataA = toolPayload(callTool(tokensA.accessToken(), "dms_probe_tenant", "{}")).path("data");
        assertThat(dataA.path("tenantId").asLong()).isEqualTo(TENANT_A_ID);
        assertThat(textValues(dataA.path("domains"))).containsExactly("order");
        assertThat(observedTenantIds).isNotEmpty().containsOnly(TENANT_A_ID);
        assertThat(TenantContext.getTenantId()).isNull();

        observedTenantIds.clear();
        JsonNode dataB = toolPayload(callTool(tokensB.accessToken(), "dms_probe_tenant", "{}")).path("data");
        assertThat(dataB.path("tenantId").asLong()).isEqualTo(TENANT_B_ID);
        assertThat(observedTenantIds).isNotEmpty().containsOnly(TENANT_B_ID);
        assertThat(TenantContext.getTenantId()).isNull();

        String crossTenantToken = tokenCodec.issueAccessToken(String.valueOf(TENANT_B_ID),
                String.valueOf(TENANT_B_USER_ID), "TENANT", clientId, tokensA.grantId(),
                List.of(SCOPE), Map.of("domains", List.of("order")), 3600);
        mockMvc.perform(mcpRequest(crossTenantToken, "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"ping\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));

        mockMvc.perform(post("/api/agent/grants/" + tokensA.grantId() + "/revoke")
                        .header("Authorization", "Bearer " + humanB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
        assertThat(grantStore.findById("10", tokensA.grantId()).orElseThrow().status()).isEqualTo("ACTIVE");
        mockMvc.perform(get("/api/agent/grants").header("Authorization", "Bearer " + humanB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(String.valueOf(tokensB.grantId())));

        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);
        String distributorToken = withServletContext(
                () -> new DistributorAuthSessionFacadeImpl().issueToken(TENANT_A_ID, DISTRIBUTOR_ID));

        mockMvc.perform(consentContextRequest(clientId).header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(consentContextRequest(clientId).header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(post("/oauth/authorize/decision")
                        .header("Authorization", "Bearer " + platformToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"" + clientId + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(post("/oauth/authorize/decision")
                        .header("Authorization", "Bearer " + distributorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"" + clientId + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/agent/grants").header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/agent/grants").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/agent/grants"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void revokingSingleGrantCutoffsOnlyThatClientAndWritesAgentRevokeAudit() throws Exception {
        String redirect1 = "http://127.0.0.1:45678/callback";
        String redirect2 = "http://127.0.0.1:45679/callback";
        String client1 = registerClient("client-one", redirect1);
        String client2 = registerClient("client-two", redirect2);
        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        IssuedTokens first = issueTokens(humanToken, client1, redirect1, List.of("order"));
        IssuedTokens second = issueTokens(humanToken, client2, redirect2, List.of("order"));

        assertThat(rpcJson(first.accessToken(), "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}")
                .path("result").isObject()).isTrue();
        assertThat(rpcJson(second.accessToken(), "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}")
                .path("result").isObject()).isTrue();

        JsonNode grants = data(get("/api/agent/grants")
                .header("Authorization", "Bearer " + humanToken));
        assertThat(grants.size()).isEqualTo(2);
        JsonNode revoked = data(post("/api/agent/grants/" + first.grantId() + "/revoke")
                .header("Authorization", "Bearer " + humanToken));
        assertThat(revoked.path("status").asText()).isEqualTo("REVOKED");
        assertThat(revoked.path("id").asLong()).isEqualTo(first.grantId());

        mockMvc.perform(mcpRequest(first.accessToken(), "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("resource_metadata=")))
                .andExpect(jsonPath("$.error").value("invalid_token"));
        mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + first.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));
        assertThat(rpcJson(second.accessToken(), "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"ping\"}")
                .path("result").isObject()).isTrue();

        AuditLogEntity audit = auditRows.stream()
                .filter(entity -> "AGENT_GRANT_REVOKED".equals(entity.getAction()))
                .findFirst()
                .orElseThrow();
        assertThat(audit.getChannel()).isEqualTo("agent");
        assertThat(audit.getTenantId()).isEqualTo(TENANT_A_ID);
        assertThat(audit.getOperatorId()).isEqualTo(TENANT_A_USER_ID);
        assertThat(audit.getTargetType()).isEqualTo("OAUTH_GRANT");
        assertThat(audit.getTargetId()).isEqualTo(String.valueOf(first.grantId()));
        assertThat(audit.getResult()).isEqualTo("SUCCESS");
        assertThat(audit.getDetail()).contains("clientId=" + client1, "grantId=" + first.grantId());
    }

    @Test
    void passwordChangeTokenVersionIncrementCutoffsExistingUnexpiredToken() throws Exception {
        String clientId = registerClient("dms-it-token-version", REDIRECT_URI);
        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        IssuedTokens tokens = issueTokens(humanToken, clientId, REDIRECT_URI, List.of("order"));

        assertThat(rpcJson(tokens.accessToken(), "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}")
                .path("result").isObject()).isTrue();

        updateUser(TENANT_A_ID, TENANT_A_USER_ID, true, 2, ALL_TENANT_PERMISSIONS);

        mockMvc.perform(mcpRequest(tokens.accessToken(), "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));
        mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));
    }

    @Test
    void disabledAccountAndSuspendedTenantCutoffExistingUnexpiredTokens() throws Exception {
        String clientId = registerClient("dms-it-cutoff", REDIRECT_URI);
        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        IssuedTokens tokens = issueTokens(humanToken, clientId, REDIRECT_URI, List.of("order"));
        String ping = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";

        assertThat(rpcJson(tokens.accessToken(), ping).path("result").isObject()).isTrue();

        updateUser(TENANT_A_ID, TENANT_A_USER_ID, false, 1, ALL_TENANT_PERMISSIONS);
        mockMvc.perform(mcpRequest(tokens.accessToken(), ping))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));
        mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));

        updateUser(TENANT_A_ID, TENANT_A_USER_ID, true, 1, ALL_TENANT_PERMISSIONS);
        assertThat(rpcJson(tokens.accessToken(), ping).path("result").isObject()).isTrue();

        // 平台停用租户会同时递增该租户全部账号 token_version
        updateTenant(TENANT_A_ID, "Tenant A", false);
        updateUser(TENANT_A_ID, TENANT_A_USER_ID, true, 2, ALL_TENANT_PERMISSIONS);
        mockMvc.perform(mcpRequest(tokens.accessToken(), ping))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Content-Type", containsString(MediaType.APPLICATION_JSON_VALUE)))
                .andExpect(jsonPath("$.code").value(40302))
                .andExpect(jsonPath("$.message").value("租户已停用"));
        mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokens.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Content-Type", containsString(MediaType.APPLICATION_JSON_VALUE)))
                .andExpect(jsonPath("$.code").value(40302))
                .andExpect(jsonPath("$.message").value("租户已停用"));

        updateTenant(TENANT_A_ID, "Tenant A", true);
        mockMvc.perform(mcpRequest(tokens.accessToken(), ping))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));
        mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_token"));
        String refreshedAccessToken = tokenCodec.issueAccessToken(String.valueOf(TENANT_A_ID),
                String.valueOf(TENANT_A_USER_ID), "TENANT", clientId, tokens.grantId(),
                List.of(SCOPE), Map.of("domains", List.of("order")), 3600);
        assertThat(rpcJson(refreshedAccessToken, ping).path("result").isObject()).isTrue();
        mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + refreshedAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void agentRateLimitReturns429WithRetryAfterInsteadOf500() throws Exception {
        mcpProperties.getRateLimit().setPerMinute(1);
        mcpProperties.getRateLimit().setPerDay(1000);
        String clientId = registerClient("dms-it-ratelimit", REDIRECT_URI);
        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        IssuedTokens tokens = issueTokens(humanToken, clientId, REDIRECT_URI, List.of("order"));

        mockMvc.perform(post("/api/agent/tools/dms_probe_tenant")
                        .header("Authorization", "Bearer " + tokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/agent/tools/dms_probe_tenant")
                        .header("Authorization", "Bearer " + tokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value(42900));

        mockMvc.perform(mcpRequest(tokens.accessToken(), """
                        {"jsonrpc":"2.0","id":99,"method":"tools/call",
                         "params":{"name":"dms_probe_tenant","arguments":{}}}
                        """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value(42900));
    }

    @Test
    void errorAdviceMapsForbiddenBadRequestAndNotFoundToSemanticStatuses() throws Exception {
        String clientId = registerClient("dms-it-error-advice", REDIRECT_URI);
        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);

        mockMvc.perform(get("/api/agent/grants").header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mockMvc.perform(get("/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", clientId)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("scope", SCOPE)
                        .param("state", "state-bad")
                        .param("code_challenge", "challenge")
                        .param("code_challenge_method", "plain"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(get("/api/agent/oauth/consent-context")
                        .header("Authorization", "Bearer " + humanToken)
                        .param("redirectUri", REDIRECT_URI))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(post("/api/agent/grants/2138183355545260034/revoke")
                        .header("Authorization", "Bearer " + humanToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    @Test
    void grantViewIdSerializesAsJsonStringToPreserve19DigitSnowflakePrecision() throws Exception {
        String clientId = registerClient("dms-it-grant-id", REDIRECT_URI);
        String humanToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        IssuedTokens tokens = issueTokens(humanToken, clientId, REDIRECT_URI, List.of("order"));
        assertThat(tokens.grantId()).isGreaterThan(9_007_199_254_740_991L);

        String listBody = mockMvc.perform(get("/api/agent/grants")
                        .header("Authorization", "Bearer " + humanToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode idNode = objectMapper.readTree(listBody).path("data").get(0).path("id");
        assertThat(idNode.isTextual()).isTrue();
        assertThat(idNode.asText()).isEqualTo(String.valueOf(tokens.grantId()));
        assertThat(listBody).contains("\"id\":\"" + tokens.grantId() + "\"");

        String revokeBody = mockMvc.perform(post("/api/agent/grants/" + tokens.grantId() + "/revoke")
                        .header("Authorization", "Bearer " + humanToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode revokedId = objectMapper.readTree(revokeBody).path("data").path("id");
        assertThat(revokedId.isTextual()).isTrue();
        assertThat(revokedId.asText()).isEqualTo(String.valueOf(tokens.grantId()));
    }

    private void stubMappers(OAuthClientMapper clientMapper, OAuthGrantMapper grantMapper) {
        when(clientMapper.findByClientIdForTenant(nullable(String.class), nullable(Long.class)))
                .thenAnswer(inv -> {
                    String clientId = inv.getArgument(0);
                    Long tenantId = inv.getArgument(1);
                    OAuthClientEntity entity = clientRows.get(clientId);
                    if (entity == null) {
                        return null;
                    }
                    if (entity.getTenantId() == null || entity.getTenantId().equals(tenantId)) {
                        return entity;
                    }
                    return null;
                });
        when(clientMapper.insert(any(OAuthClientEntity.class))).thenAnswer(inv -> {
            OAuthClientEntity entity = inv.getArgument(0);
            clientRows.put(entity.getClientId(), entity);
            return 1;
        });

        when(grantMapper.insert(any(OAuthGrantEntity.class))).thenAnswer(inv -> {
            OAuthGrantEntity entity = inv.getArgument(0);
            grantRows.put(entity.getId(), entity);
            return 1;
        });
        when(grantMapper.findByIdForTenant(anyLong(), anyLong())).thenAnswer(inv -> {
            long tenantId = ((Number) inv.getArgument(0)).longValue();
            long id = ((Number) inv.getArgument(1)).longValue();
            OAuthGrantEntity entity = grantRows.get(id);
            if (entity == null || !Long.valueOf(tenantId).equals(entity.getTenantId())) {
                return null;
            }
            return entity;
        });
        when(grantMapper.findByRefreshTokenHash(nullable(String.class))).thenAnswer(inv -> {
            String hash = inv.getArgument(0);
            if (hash == null) {
                return null;
            }
            return grantRows.values().stream()
                    .filter(entity -> hash.equals(entity.getRefreshTokenHash()))
                    .findFirst()
                    .orElse(null);
        });
        when(grantMapper.rotateRefreshToken(anyLong(), anyLong(), nullable(String.class),
                nullable(String.class), any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenAnswer(inv -> {
                    long tenantId = ((Number) inv.getArgument(0)).longValue();
                    long id = ((Number) inv.getArgument(1)).longValue();
                    String expectedHash = inv.getArgument(2);
                    String nextHash = inv.getArgument(3);
                    LocalDateTime now = inv.getArgument(4);
                    LocalDateTime expiresAt = inv.getArgument(5);
                    OAuthGrantEntity entity = grantRows.get(id);
                    if (entity == null
                            || !Long.valueOf(tenantId).equals(entity.getTenantId())
                            || !"ACTIVE".equals(entity.getStatus())
                            || entity.getRevokedAt() != null
                            || !Objects.equals(expectedHash, entity.getRefreshTokenHash())) {
                        return 0;
                    }
                    entity.setRefreshTokenHash(nextHash);
                    entity.setLastUsedAt(now);
                    entity.setExpiresAt(expiresAt);
                    entity.setUpdatedAt(now);
                    return 1;
                });
        when(grantMapper.markRevoked(anyLong(), anyLong(), any(LocalDateTime.class))).thenAnswer(inv -> {
            long tenantId = ((Number) inv.getArgument(0)).longValue();
            long id = ((Number) inv.getArgument(1)).longValue();
            LocalDateTime revokedAt = inv.getArgument(2);
            OAuthGrantEntity entity = grantRows.get(id);
            if (entity == null || !Long.valueOf(tenantId).equals(entity.getTenantId())) {
                return 0;
            }
            entity.setStatus("REVOKED");
            entity.setRevokedAt(revokedAt);
            entity.setUpdatedAt(revokedAt);
            return 1;
        });
        when(grantMapper.revokeByOwner(anyLong(), anyLong(), anyLong(), any(LocalDateTime.class)))
                .thenAnswer(inv -> {
                    long tenantId = ((Number) inv.getArgument(0)).longValue();
                    long userId = ((Number) inv.getArgument(1)).longValue();
                    long id = ((Number) inv.getArgument(2)).longValue();
                    LocalDateTime revokedAt = inv.getArgument(3);
                    OAuthGrantEntity entity = grantRows.get(id);
                    if (entity == null || !Long.valueOf(tenantId).equals(entity.getTenantId())
                            || !Long.valueOf(userId).equals(entity.getUserId())) {
                        return 0;
                    }
                    entity.setStatus("REVOKED");
                    entity.setRevokedAt(revokedAt);
                    entity.setUpdatedAt(revokedAt);
                    return 1;
                });
        when(grantMapper.touchLastUsed(anyLong(), anyLong(), any(LocalDateTime.class))).thenAnswer(inv -> {
            long tenantId = ((Number) inv.getArgument(0)).longValue();
            long id = ((Number) inv.getArgument(1)).longValue();
            LocalDateTime usedAt = inv.getArgument(2);
            OAuthGrantEntity entity = grantRows.get(id);
            if (entity == null || !Long.valueOf(tenantId).equals(entity.getTenantId())) {
                return 0;
            }
            entity.setLastUsedAt(usedAt);
            entity.setUpdatedAt(usedAt);
            return 1;
        });
        when(grantMapper.listByOwner(anyLong(), anyLong())).thenAnswer(inv -> {
            long tenantId = ((Number) inv.getArgument(0)).longValue();
            long userId = ((Number) inv.getArgument(1)).longValue();
            return grantRows.values().stream()
                    .filter(entity -> Long.valueOf(tenantId).equals(entity.getTenantId())
                            && Long.valueOf(userId).equals(entity.getUserId()))
                    .sorted(Comparator.comparing(OAuthGrantEntity::getCreatedAt,
                                    Comparator.nullsLast(Comparator.reverseOrder()))
                            .thenComparing(OAuthGrantEntity::getId, Comparator.reverseOrder()))
                    .toList();
        });
        when(grantMapper.listByTenant(anyLong())).thenAnswer(inv -> {
            long tenantId = ((Number) inv.getArgument(0)).longValue();
            return grantRows.values().stream()
                    .filter(entity -> Long.valueOf(tenantId).equals(entity.getTenantId()))
                    .sorted(Comparator.comparing(OAuthGrantEntity::getCreatedAt,
                                    Comparator.nullsLast(Comparator.reverseOrder()))
                            .thenComparing(OAuthGrantEntity::getId, Comparator.reverseOrder()))
                    .toList();
        });
    }

    private void updateTenant(long tenantId, String name, boolean active) {
        tenants.put(tenantId, new TenantSummaryView(tenantId, "t-" + tenantId, name, active));
    }

    private void updateUser(long tenantId, long userId, boolean active, int tokenVersion,
                            Set<String> permissions) {
        users.put(tenantId + ":" + userId, new TenantUserSecuritySnapshot(
                userId, "user-" + userId, active, tokenVersion, permissions));
    }

    private String registerClient(String clientName, String redirectUri) throws Exception {
        MvcResult result = mockMvc.perform(post("/oauth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dcrPayload(clientName, redirectUri)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.client_id", startsWith("dcr_")))
                .andExpect(jsonPath("$.client_name").value(clientName))
                .andExpect(jsonPath("$.redirect_uris[0]").value(redirectUri))
                .andExpect(jsonPath("$.token_endpoint_auth_method").value("none"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("client_id").asText();
    }

    private String dcrPayload(String clientName, String redirectUri) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("client_name", clientName);
        payload.put("redirect_uris", List.of(redirectUri));
        payload.put("grant_types", List.of("authorization_code", "refresh_token"));
        payload.put("response_types", List.of("code"));
        payload.put("token_endpoint_auth_method", "none");
        payload.put("scope", SCOPE);
        return objectMapper.writeValueAsString(payload);
    }

    private String decisionPayload(String clientId, String redirectUri, String state, String challenge,
                                   Map<String, List<String>> resourceScopes) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("clientId", clientId);
        payload.put("redirectUri", redirectUri);
        payload.put("scope", SCOPE);
        payload.put("state", state);
        payload.put("codeChallenge", challenge);
        payload.put("codeChallengeMethod", "S256");
        payload.put("approved", true);
        payload.put("resourceScopes", resourceScopes);
        return objectMapper.writeValueAsString(payload);
    }

    private String approve(String humanToken, String clientId, String redirectUri, String state,
                           String challenge, Map<String, List<String>> resourceScopes) throws Exception {
        MvcResult result = mockMvc.perform(post("/oauth/authorize/decision")
                        .header("Authorization", "Bearer " + humanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionPayload(clientId, redirectUri, state, challenge, resourceScopes)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode decision = objectMapper.readTree(
                        result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
        assertThat(decision.path("approved").asBoolean()).isTrue();
        assertThat(decision.path("redirectUrl").asText())
                .contains("code=" + decision.path("code").asText())
                .contains("state=" + state);
        return decision.path("code").asText();
    }

    private IssuedTokens issueTokens(String humanToken, String clientId, String redirectUri,
                                     List<String> domains) throws Exception {
        String verifier = "it-pkce-verifier-" + UUID.randomUUID() + "-abcdefghijklmnopqrstuvwxyz";
        String code = approve(humanToken, clientId, redirectUri, "state-" + UUID.randomUUID(),
                s256(verifier), Map.of("domains", domains));
        JsonNode tokens = tokenForm(Map.of(
                "grant_type", "authorization_code",
                "code", code,
                "redirect_uri", redirectUri,
                "client_id", clientId,
                "code_verifier", verifier));
        String accessToken = tokens.path("access_token").asText();
        String refreshToken = tokens.path("refresh_token").asText();
        assertThat(accessToken).isNotBlank();
        assertThat(refreshToken).isNotBlank();
        AgentJwtTokenCodec.AgentTokenClaims claims = tokenCodec.parseAndVerify(accessToken);
        return new IssuedTokens(accessToken, refreshToken, claims.grantId());
    }

    private JsonNode tokenForm(Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder builder = post("/oauth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        params.forEach(builder::param);
        MvcResult result = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private MockHttpServletRequestBuilder mcpRequest(String token, String body) {
        MockHttpServletRequestBuilder builder = post("/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(body);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    private JsonNode rpcJson(String token, String body) throws Exception {
        MvcResult result = mockMvc.perform(mcpRequest(token, body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode callTool(String token, String toolName, String argumentsJson) throws Exception {
        String request = """
                {"jsonrpc":"2.0","id":%d,"method":"tools/call",
                 "params":{"name":"%s","arguments":%s}}
                """.formatted(System.nanoTime() & 0x7fffffff, toolName, argumentsJson);
        JsonNode response = rpcJson(token, request);
        assertThat(response.path("error").isMissingNode())
                .as("unexpected JSON-RPC error: %s", response)
                .isTrue();
        return response.path("result");
    }

    private JsonNode toolPayload(JsonNode toolResult) throws Exception {
        assertThat(toolResult.path("isError").asBoolean()).isFalse();
        return objectMapper.readTree(toolResult.path("content").get(0).path("text").asText());
    }

    private JsonNode data(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(json).path("data");
    }

    private MockHttpServletRequestBuilder consentContextRequest(String clientId) {
        return get("/api/agent/oauth/consent-context")
                .param("clientId", clientId)
                .param("redirectUri", REDIRECT_URI)
                .param("scope", SCOPE)
                .param("state", "state-1");
    }

    private static List<String> textValues(JsonNode array) {
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            values.add(item.asText());
        }
        return values;
    }

    private String issueTenantToken(long userId, long tenantId) {
        return withServletContext(() -> {
            IamStpKit.TENANT.login(userId);
            IamStpKit.TENANT.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
            return IamStpKit.TENANT.getTokenValue();
        });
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

    private static String s256(String value) throws Exception {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
    }

    private record IssuedTokens(String accessToken, String refreshToken, long grantId) {
    }

    private static final class ProbeTenantTool implements AiTool {

        @Override
        public String name() {
            return "dms_probe_tenant";
        }

        @Override
        public String title() {
            return "探测租户上下文";
        }

        @Override
        public String description() {
            return "只读返回当前 Agent 的租户与授权业务域";
        }

        @Override
        public AiToolRiskLevel riskLevel() {
            return AiToolRiskLevel.L1_READ;
        }

        @Override
        public Set<AiToolChannel> channels() {
            return Set.of(AiToolChannel.MCP);
        }

        @Override
        public String inputSchemaJson() {
            return "{\"type\":\"object\"}";
        }

        @Override
        public Object execute(AiToolContext context, Map<String, Object> arguments) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("tenantId", TenantContext.requireTenantId());
            data.put("domains", new ArrayList<>(context.principal().scopeValues("domains")));
            data.put("actorType", context.principal().actorType().name());
            return data;
        }
    }

    private static final class ProbeContactsTool implements AiTool {

        @Override
        public String name() {
            return "dms_probe_contacts";
        }

        @Override
        public String title() {
            return "探测联系人脱敏";
        }

        @Override
        public String description() {
            return "只读返回含敏感信息的测试数据，用于验证输出脱敏";
        }

        @Override
        public AiToolRiskLevel riskLevel() {
            return AiToolRiskLevel.L1_READ;
        }

        @Override
        public Set<AiToolChannel> channels() {
            return Set.of(AiToolChannel.MCP);
        }

        @Override
        public String inputSchemaJson() {
            return "{\"type\":\"object\"}";
        }

        @Override
        public Object execute(AiToolContext context, Map<String, Object> arguments) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("tenantId", TenantContext.requireTenantId());
            data.put("mobile", "13800138000");
            data.put("idCard", "110101199001011234");
            data.put("argEcho", arguments.get("echo"));
            data.put("domains", new ArrayList<>(context.principal().scopeValues("domains")));
            return data;
        }
    }
}
