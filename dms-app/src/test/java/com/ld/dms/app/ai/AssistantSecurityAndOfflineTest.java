package com.ld.dms.app.ai;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;
import com.cxl.ai.copilot.assistant.api.AssistantController;
import com.cxl.ai.copilot.assistant.api.AssistantExceptionHandler;
import com.cxl.ai.copilot.assistant.application.AssistantChatService;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.assistant.store.InMemoryAssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.InMemoryAssistantSessionStore;
import com.cxl.ai.copilot.core.llm.OpenAiCompatClient;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.support.IdGenerator;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.assistant.config.DmsAssistantConfig;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import com.ld.dms.tenant.application.DistributorAuthSessionFacadeImpl;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 应用内帮助助手基础安全与离线降级回归：真实 DmsPrincipalResolver / DmsAssistantChatService /
 * KnowledgeSearchService / DMS 限流与提示词装配，覆盖双通道 audience、拒分销商与匿名、
 * 忽略 X-Tenant-Id 防串租、未配置 API Key 的 OFFLINE_SEARCH 降级、限流 429 与 L0 工具边界。
 */
class AssistantSecurityAndOfflineTest {

    private static final long TENANT_A_ID = 10L;
    private static final long TENANT_B_ID = 20L;
    private static final long TENANT_A_USER_ID = 1001L;
    private static final long TENANT_B_USER_ID = 2001L;
    private static final long PLATFORM_ADMIN_ID = 1L;
    private static final long DISTRIBUTOR_ID = 9001L;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final DmsAssistantConfig config = new DmsAssistantConfig();

    private TenantQueryFacade tenantQueryFacade;
    private AiAssistantProperties properties;
    private AssistantChatService chatService;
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

        tenantQueryFacade = mock(TenantQueryFacade.class);
        when(tenantQueryFacade.isTenantActive(TENANT_A_ID)).thenReturn(true);
        when(tenantQueryFacade.isTenantActive(TENANT_B_ID)).thenReturn(true);
        when(tenantQueryFacade.findTenantUserSecurity(TENANT_A_ID, TENANT_A_USER_ID))
                .thenReturn(Optional.of(new TenantUserSecuritySnapshot(TENANT_A_USER_ID, "tenant_admin",
                        true, 1, Set.of("distributor:read"))));
        when(tenantQueryFacade.findTenantUserSecurity(TENANT_B_ID, TENANT_B_USER_ID))
                .thenReturn(Optional.of(new TenantUserSecuritySnapshot(TENANT_B_USER_ID, "tenant_admin_b",
                        true, 1, Set.of("distributor:read"))));

        properties = new AiAssistantProperties();
        properties.setAppName("分销管理系统 DMS");
        properties.setBaseUrl("");
        properties.setApiKey("");
        properties.getRateLimit().setPerMinute(10);
        properties.getRateLimit().setPerDay(200);
        properties.setAssistantTools(List.of("dms_search_orders"));

        KnowledgeBundleLoader loader = new KnowledgeBundleLoader(objectMapper, properties) {
            @Override
            public KnowledgeBundle bundle() {
                return testBundle();
            }
        };
        KnowledgeSearchService searchService = new KnowledgeSearchService(loader);
        AssistantMessageStore messageStore = new InMemoryAssistantMessageStore();
        AssistantSessionStore sessionStore = new InMemoryAssistantSessionStore(messageStore);
        AiRateLimiter rateLimiter = config.aiRateLimiter(noRedisson());
        PromptTemplateProvider promptProvider = config.promptTemplateProvider(properties);
        SuggestionProvider suggestionProvider = config.suggestionProvider();
        IdGenerator idGenerator = config.idGenerator();
        PiiSanitizer piiSanitizer = new PiiSanitizer(objectMapper);
        OpenAiCompatClient llmClient = new OpenAiCompatClient(properties.toOpenAiConfig(), objectMapper);
        AiToolRegistry toolRegistry = new AiToolRegistry(List.of(new ProbeL1Tool()));

        PrincipalResolver principalResolver = config.principalResolver(tenantQueryFacade);
        chatService = config.assistantChatService(properties, sessionStore, messageStore, searchService,
                promptProvider, suggestionProvider, llmClient, rateLimiter, piiSanitizer,
                toolRegistry, idGenerator, objectMapper);

        // 宿主 GlobalExceptionHandler 先于 kit Advice 注册，复现真实运行期双 Advice 竞争
        mockMvc = MockMvcBuilders.standaloneSetup(new AssistantController(chatService, principalResolver))
                .setControllerAdvice(new GlobalExceptionHandler(), new AssistantExceptionHandler())
                .setMessageConverters(new StringHttpMessageConverter(StandardCharsets.UTF_8),
                        new MappingJackson2HttpMessageConverter(objectMapper))
                .addPlaceholderValue("cxl.ai.assistant.base-path", "/api/assistant")
                .build();
    }

    @AfterEach
    void tearDown() {
        SaManager.setSaTokenContext(previousSaTokenContext);
        SaManager.setSaTokenDao(previousSaTokenDao);
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void tenantAndPlatformTokensGetAudienceSpecificSuggestionsAndOfflineAnswers() throws Exception {
        String tenantToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);

        JsonNode tenantSuggestions = data(get("/api/assistant/suggestions")
                .header("Authorization", "Bearer " + tenantToken)
                .param("currentPath", "/tenant/distributors"));
        assertThat(tenantSuggestions.path("mode").asText()).isEqualTo("offline");
        assertThat(questionTexts(tenantSuggestions))
                .contains("分销商入驻审核怎么操作？")
                .doesNotContain("怎么开通一个新租户？");

        JsonNode platformSuggestions = data(get("/api/assistant/suggestions")
                .header("Authorization", "Bearer " + platformToken)
                .param("currentPath", "/platform/tenants"));
        assertThat(platformSuggestions.path("mode").asText()).isEqualTo("offline");
        assertThat(questionTexts(platformSuggestions))
                .contains("怎么开通一个新租户？")
                .doesNotContain("分销商入驻审核怎么操作？");

        String tenantStream = chatStream(tenantToken, """
                {"question":"清退分销商前需要满足哪些前置条件？","currentPath":"/tenant/distributors"}
                """, null);
        assertThat(tenantStream)
                .contains("event:meta", "event:delta", "event:references", "event:routes", "event:done")
                .contains("清退分销商前需要满足以下前置条件")
                .contains("OFFLINE_SEARCH")
                .contains("[分销商列表](/tenant/distributors)")
                .doesNotContain("停用租户会产生")
                .doesNotContain("[结算账户](/tenant/settlement/accounts)")
                .doesNotContain("(/platform/tenants)")
                .doesNotContain("\"path\":\"/tenant/settlement/accounts\"")
                .doesNotContain("\"path\":\"/platform/");

        String platformStream = chatStream(platformToken, """
                {"question":"停用租户会产生什么影响？","currentPath":"/platform/tenants"}
                """, null);
        assertThat(platformStream)
                .contains("停用租户会产生以下影响")
                .contains("OFFLINE_SEARCH")
                .contains("[租户管理](/platform/tenants)")
                .doesNotContain("清退分销商前需要满足");
    }

    @Test
    void suspendedTenantFailsClosedWith403JsonOnSuggestionsAndChatStream() throws Exception {
        when(tenantQueryFacade.isTenantActive(TENANT_A_ID)).thenReturn(false);
        String tenantToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);

        mockMvc.perform(get("/api/assistant/suggestions")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Content-Type", containsString(MediaType.APPLICATION_JSON_VALUE)))
                .andExpect(jsonPath("$.code").value(40302))
                .andExpect(jsonPath("$.message").value("租户已停用"));

        MvcResult streamError = mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + tenantToken)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"清退分销商前需要满足哪些前置条件？\"}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Content-Type", containsString(MediaType.APPLICATION_JSON_VALUE)))
                .andReturn();
        String streamBody = streamError.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(streamBody).isNotBlank();
        JsonNode streamJson = objectMapper.readTree(streamBody);
        assertThat(streamJson.path("code").asInt()).isEqualTo(40302);
        assertThat(streamJson.path("message").asText()).isEqualTo("租户已停用");

        when(tenantQueryFacade.isTenantActive(TENANT_A_ID)).thenReturn(true);
        mockMvc.perform(get("/api/assistant/suggestions")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void disabledTenantUserStaysUnauthorizedOnAssistantSurfaces() throws Exception {
        when(tenantQueryFacade.findTenantUserSecurity(TENANT_A_ID, TENANT_A_USER_ID))
                .thenReturn(Optional.of(new TenantUserSecuritySnapshot(TENANT_A_USER_ID, "tenant_admin",
                        false, 2, Set.of("distributor:read"))));
        String tenantToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);

        mockMvc.perform(get("/api/assistant/suggestions")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + tenantToken)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"清退分销商前需要满足哪些前置条件？\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void distributorAndAnonymousRequestsAreRejected() throws Exception {
        String distributorToken = withServletContext(
                () -> new DistributorAuthSessionFacadeImpl().issueToken(TENANT_A_ID, DISTRIBUTOR_ID));

        mockMvc.perform(get("/api/assistant/suggestions")
                        .header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + distributorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"怎么调整分销商的上级？\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/assistant/sessions")
                        .header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        mockMvc.perform(get("/api/assistant/suggestions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"怎么调整分销商的上级？\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void exceptionAdviceReturnsSemanticStatusesAndJsonBodyOnEventStreamEndpoint() throws Exception {
        String tenantToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        String distributorToken = withServletContext(
                () -> new DistributorAuthSessionFacadeImpl().issueToken(TENANT_A_ID, DISTRIBUTOR_ID));

        mockMvc.perform(get("/api/assistant/suggestions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/assistant/suggestions")
                        .header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/assistant/sessions/123456789")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));

        MvcResult eventStreamError = mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + tenantToken)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString(MediaType.APPLICATION_JSON_VALUE)))
                .andReturn();
        String eventStreamBody = eventStreamError.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(eventStreamBody).isNotBlank();
        assertThat(objectMapper.readTree(eventStreamBody).path("code").asInt()).isEqualTo(40000);

        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    void forgedTenantHeaderCannotCrossTenantSessionAccessOrWrite() throws Exception {
        String tenantAToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);
        String tenantBToken = issueTenantToken(TENANT_B_USER_ID, TENANT_B_ID);

        JsonNode created = data(post("/api/assistant/sessions")
                .header("Authorization", "Bearer " + tenantAToken)
                .header("X-Tenant-Id", String.valueOf(TENANT_B_ID))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"隔离测试\",\"lastPagePath\":\"/tenant/distributors\"}"));
        String sessionId = created.path("id").asText();
        assertThat(sessionId).isNotBlank();

        mockMvc.perform(get("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + tenantAToken)
                        .header("X-Tenant-Id", String.valueOf(TENANT_B_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.session.id").value(sessionId));

        mockMvc.perform(get("/api/assistant/sessions")
                        .header("Authorization", "Bearer " + tenantBToken)
                        .header("X-Tenant-Id", String.valueOf(TENANT_A_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(get("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + tenantBToken)
                        .header("X-Tenant-Id", String.valueOf(TENANT_A_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
        mockMvc.perform(delete("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + tenantBToken)
                        .header("X-Tenant-Id", String.valueOf(TENANT_A_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));

        String stream = chatStream(tenantAToken, """
                {"sessionId":"%s","question":"清退分销商前需要满足哪些前置条件？","currentPath":"/tenant/distributors"}
                """.formatted(sessionId), String.valueOf(TENANT_B_ID));
        assertThat(stream).contains("event:done", "清退分销商前需要满足以下前置条件");

        mockMvc.perform(get("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + tenantAToken)
                        .header("X-Tenant-Id", String.valueOf(TENANT_B_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages.length()").value(2));
        mockMvc.perform(get("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + tenantBToken)
                        .header("X-Tenant-Id", String.valueOf(TENANT_A_ID)))
                .andExpect(status().isNotFound());
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void offlineFallbackReturnsMatchedSectionsAndRateLimitReturns429WithRetryAfter() throws Exception {
        assertThat(properties.isOnline()).isFalse();
        String tenantToken = issueTenantToken(TENANT_A_USER_ID, TENANT_A_ID);

        String stream = chatStream(tenantToken, """
                {"question":"清退分销商前需要满足哪些前置条件？","currentPath":"/tenant/distributors"}
                """, null);
        assertThat(stream)
                .contains("OFFLINE_SEARCH")
                .contains("\"docId\":\"01-distributor-and-hierarchy\"")
                .contains("\"sectionId\":\"section-1\"")
                .contains("清退分销商前需要满足以下前置条件");

        properties.getRateLimit().setPerMinute(3);
        for (int i = 0; i < 2; i += 1) {
            String body = chatStream(tenantToken, """
                    {"question":"清退分销商前需要满足哪些前置条件？"}
                    """, null);
            assertThat(body).contains("event:done");
        }
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"清退分销商前需要满足哪些前置条件？\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value(429));
    }

    @Test
    void platformTokenAskingTenantQuestionGetsNoTenantRoutesOrTenantChunks() throws Exception {
        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);
        String stream = chatStream(platformToken, """
                {"question":"清退分销商前需要满足哪些前置条件？","currentPath":"/tenant/distributors"}
                """, null);

        assertThat(stream)
                .contains("event:done")
                .doesNotContain("清退分销商前需要满足以下前置条件")
                .doesNotContain("01-distributor-and-hierarchy")
                .doesNotContain("/tenant/distributors")
                .doesNotContain("/tenant/settlement/accounts");

        List<String> docIds = new ArrayList<>();
        sseEventJson(stream, "references").path("references")
                .forEach(ref -> docIds.add(ref.path("docId").asText()));
        assertThat(docIds).doesNotContain("01-distributor-and-hierarchy");

        List<String> routePaths = new ArrayList<>();
        sseEventJson(stream, "routes").path("routes")
                .forEach(route -> routePaths.add(route.path("path").asText()));
        assertThat(routePaths).noneMatch(path -> path.startsWith("/tenant/"));
    }

    @Test
    void assistantToolsAreForcedEmptyToKeepL0ReadOnlyBoundary() {
        assertThat(properties.getAssistantTools()).isEmpty();

        PrincipalContext tenantPrincipal = new PrincipalContext(String.valueOf(TENANT_A_ID),
                String.valueOf(TENANT_A_USER_ID), "TENANT", Set.of("distributor:read"), Map.of(), false,
                PrincipalContext.ActorType.HUMAN);
        List<String> toolNames = chatService.toolSpecsFor(tenantPrincipal).stream()
                .map(OpenAiCompatClient.ToolSpec::name)
                .toList();
        assertThat(toolNames)
                .containsExactly("search_help_docs", "get_help_section", "lookup_permitted_routes")
                .doesNotContain("dms_search_orders");
    }

    private String chatStream(String token, String json, String forgedTenantId) throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/assistant/chat/stream")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
        if (forgedTenantId != null) {
            builder.header("X-Tenant-Id", forgedTenantId);
        }
        MvcResult started = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult completed = mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(started))
                .andReturn();
        assertThat(completed.getRequest().isAsyncStarted()).isFalse();
        return started.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private JsonNode sseEventJson(String stream, String eventName) throws Exception {
        for (String block : stream.split("\n\n")) {
            String event = null;
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) {
                    event = line.substring("event:".length()).trim();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring("data:".length()));
                }
            }
            if (eventName.equals(event) && data.length() > 0) {
                return objectMapper.readTree(data.toString());
            }
        }
        throw new AssertionError("missing SSE event " + eventName + " in " + stream);
    }

    private JsonNode data(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(json).path("data");
    }

    private static List<String> questionTexts(JsonNode suggestions) {
        List<String> questions = new ArrayList<>();
        for (JsonNode item : suggestions.path("questions")) {
            questions.add(item.path("question").asText());
        }
        return questions;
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

    @SuppressWarnings("unchecked")
    private static ObjectProvider<RedissonClient> noRedisson() {
        ObjectProvider<RedissonClient> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }

    private static KnowledgeBundleLoader.KnowledgeBundle testBundle() {
        List<KnowledgeModels.Chunk> chunks = List.of(
                new KnowledgeModels.Chunk(
                        "chunk-tenant-1",
                        "01-distributor-and-hierarchy",
                        "分销商入驻与层级治理操作手册",
                        "section-1",
                        "1.1 清退分销商",
                        "distributor",
                        "help",
                        3,
                        "清退分销商前需要满足以下前置条件：名下无未结算的逆向订单、无待处理提现申请、无下线分销商。"
                                + "批准后可在「分销商列表」页面完成清退，并在「结算账户」中核对余额；"
                                + "平台治理事项请联系平台超级管理员处理。",
                        List.of("TENANT")),
                new KnowledgeModels.Chunk(
                        "chunk-platform-1",
                        "01-tenant-governance",
                        "租户治理操作手册",
                        "section-1",
                        "3.1 停用租户",
                        "platform",
                        "help",
                        3,
                        "停用租户会产生以下影响：该租户全部账号立即无法登录，既有会话立即失效。"
                                + "可在「租户管理」页面重新启用。",
                        List.of("PLATFORM"))
        );
        List<KnowledgeModels.Route> routes = List.of(
                new KnowledgeModels.Route("/tenant/distributors", "分销商列表", "distributor",
                        List.of("distributor:read"), List.of("TENANT"), List.of(), false),
                new KnowledgeModels.Route("/tenant/settlement/accounts", "结算账户", "settlement",
                        List.of("settlement:read"), List.of("TENANT"), List.of(), false),
                new KnowledgeModels.Route("/platform/tenants", "租户管理", "platform",
                        List.of("PLATFORM_ADMIN"), List.of("PLATFORM"), List.of(), false)
        );
        return new KnowledgeBundleLoader.KnowledgeBundle(
                null, chunks, routes, List.of(), List.of(), List.of(), "", false);
    }

    private static final class ProbeL1Tool implements AiTool {

        @Override
        public String name() {
            return "dms_search_orders";
        }

        @Override
        public String title() {
            return "检索分销订单";
        }

        @Override
        public String description() {
            return "Test L1 read tool that must not be mounted in the L0 assistant";
        }

        @Override
        public AiToolRiskLevel riskLevel() {
            return AiToolRiskLevel.L1_READ;
        }

        @Override
        public Set<AiToolChannel> channels() {
            return Set.of(AiToolChannel.ASSISTANT);
        }

        @Override
        public String inputSchemaJson() {
            return "{\"type\":\"object\"}";
        }

        @Override
        public Object execute(AiToolContext context, Map<String, Object> arguments) {
            return Map.of("items", List.of());
        }
    }
}
