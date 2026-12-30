package com.ld.dms.assistant.config;

import com.cxl.ai.copilot.assistant.application.AssistantChatService;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.core.llm.OpenAiCompatClient;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.EphemeralStateStore;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.support.IdGenerator;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.assistant.prompt.DmsPromptTemplateProvider;
import com.ld.dms.assistant.prompt.DmsSuggestionProvider;
import com.ld.dms.assistant.spi.DmsAiRateLimiter;
import com.ld.dms.assistant.spi.DmsEphemeralStateStore;
import com.ld.dms.assistant.spi.DmsIdGenerator;
import com.ld.dms.assistant.spi.DmsPrincipalResolver;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 宿主共用 SPI 装配：覆盖 kit 自动配置默认实现，复用 DMS 多通道登录态、雪花主键、
 * Redisson 限流/短态存储与 DMS 专属提示词；一期锁定 L0 纯文档问答边界（assistant-tools: []）。
 */
@Configuration
public class DmsAssistantConfig {

    @Bean
    @ConditionalOnMissingBean
    public PrincipalResolver principalResolver(TenantQueryFacade tenantQueryFacade) {
        return new DmsPrincipalResolver(tenantQueryFacade);
    }

    @Bean
    @ConditionalOnMissingBean
    public AiRateLimiter aiRateLimiter(ObjectProvider<RedissonClient> redissonClientProvider) {
        return new DmsAiRateLimiter(redissonClientProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    public EphemeralStateStore ephemeralStateStore(ObjectProvider<RedissonClient> redissonClientProvider) {
        return new DmsEphemeralStateStore(redissonClientProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    public IdGenerator idGenerator() {
        return new DmsIdGenerator();
    }

    @Bean
    @ConditionalOnMissingBean
    public PromptTemplateProvider promptTemplateProvider(AiAssistantProperties properties) {
        return new DmsPromptTemplateProvider(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public SuggestionProvider suggestionProvider() {
        return new DmsSuggestionProvider();
    }

    @Bean
    @ConditionalOnMissingBean
    public AssistantChatService assistantChatService(AiAssistantProperties properties,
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
        // L0 边界：应用内帮助助手一期仅做纯文档问答，忽略外部配置强制不挂载任何 L1+ 工具
        properties.setAssistantTools(List.of());
        return new DmsAssistantChatService(properties, sessionStore, messageStore, searchService,
                promptProvider, suggestionProvider, llmClient, rateLimiter, piiSanitizer,
                toolRegistry, idGenerator, objectMapper);
    }
}
