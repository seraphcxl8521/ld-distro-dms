package com.ld.dms.assistant.config;

import com.cxl.ai.copilot.assistant.api.AssistantModels;
import com.cxl.ai.copilot.assistant.application.AssistantChatService;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.core.llm.OpenAiCompatClient;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.support.IdGenerator;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.assistant.spi.DmsPrincipalResolver;
import com.ld.dms.common.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 在 kit {@link AssistantChatService} 上补充 DMS 异步线程上下文传播：
 * SSE 流式任务在工作线程执行，必须按 PrincipalContext 绑定 TenantContext，结束后无条件清理。
 */
public class DmsAssistantChatService extends AssistantChatService {

    private static final Logger log = LoggerFactory.getLogger(DmsAssistantChatService.class);

    private final AiAssistantProperties properties;
    private final ObjectMapper objectMapper;
    private final PromptTemplateProvider promptProvider;
    private final ExecutorService executor;

    public DmsAssistantChatService(AiAssistantProperties properties,
                                   AssistantSessionStore sessionStore,
                                   AssistantMessageStore messageStore,
                                   KnowledgeSearchService searchService,
                                   PromptTemplateProvider promptProvider,
                                   SuggestionProvider suggestionProvider,
                                   OpenAiCompatClient llmClient,
                                   AiRateLimiter rateLimiter,
                                   PiiSanitizer piiSanitizer,
                                   AiToolRegistry toolRegistry,
                                   IdGenerator idGenerator,
                                   ObjectMapper objectMapper) {
        this(properties, sessionStore, messageStore, searchService, promptProvider, suggestionProvider,
                llmClient, rateLimiter, piiSanitizer, toolRegistry, idGenerator, objectMapper,
                Executors.newVirtualThreadPerTaskExecutor());
    }

    public DmsAssistantChatService(AiAssistantProperties properties,
                                   AssistantSessionStore sessionStore,
                                   AssistantMessageStore messageStore,
                                   KnowledgeSearchService searchService,
                                   PromptTemplateProvider promptProvider,
                                   SuggestionProvider suggestionProvider,
                                   OpenAiCompatClient llmClient,
                                   AiRateLimiter rateLimiter,
                                   PiiSanitizer piiSanitizer,
                                   AiToolRegistry toolRegistry,
                                   IdGenerator idGenerator,
                                   ObjectMapper objectMapper,
                                   ExecutorService executor) {
        super(properties, sessionStore, messageStore, searchService, promptProvider, suggestionProvider,
                llmClient, rateLimiter, piiSanitizer, toolRegistry, idGenerator, objectMapper, executor);
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.promptProvider = promptProvider;
        this.executor = executor;
    }

    @Override
    public SseEmitter streamChat(PrincipalContext principal, AssistantModels.ChatRequest request) {
        long timeoutMs = Math.max(65_000L,
                ((long) Math.max(1, properties.getTimeoutSeconds()) * 4 + 10L) * 1000L);
        SseEmitter emitter = new SseEmitter(timeoutMs);
        executor.submit(() -> {
            try {
                applyTenantContext(principal);
                streamTo(principal, request, (name, data) ->
                        emitter.send(SseEmitter.event().name(name).data(objectMapper.writeValueAsString(data))));
                emitter.complete();
            } catch (Exception ex) {
                log.warn("Assistant stream failed: {}", ex.getMessage());
                try {
                    emitter.send(SseEmitter.event().name("error").data(objectMapper.writeValueAsString(Map.of(
                            "message", promptProvider.streamErrorMessage(),
                            "fallbackMode", "OFFLINE_SEARCH"
                    ))));
                } catch (Exception ignored) {
                    // emitter may already be closed by the client
                }
                emitter.complete();
            } finally {
                TenantContext.clear();
            }
        });
        return emitter;
    }

    private static void applyTenantContext(PrincipalContext principal) {
        if (principal == null) {
            return;
        }
        if (principal.superScope() || DmsPrincipalResolver.AUDIENCE_PLATFORM.equals(principal.audience())) {
            TenantContext.setTenantId(TenantContext.PLATFORM_TENANT_ID);
            return;
        }
        try {
            long tenantId = Long.parseLong(principal.tenantId());
            if (tenantId > 0) {
                TenantContext.setTenantId(tenantId);
                return;
            }
        } catch (NumberFormatException ignored) {
            // 非法 tenantId 不绑定上下文，后续持久层 Fail-Closed 拒绝
        }
        TenantContext.clear();
    }
}
