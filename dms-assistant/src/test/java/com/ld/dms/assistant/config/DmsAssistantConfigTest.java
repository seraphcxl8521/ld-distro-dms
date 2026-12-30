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
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DmsAssistantConfigTest {

    private final DmsAssistantConfig config = new DmsAssistantConfig();

    @Test
    void wiresHostAdaptersAndForcesL0Boundary() {
        PrincipalResolver principalResolver = config.principalResolver(mock(TenantQueryFacade.class));
        AiRateLimiter rateLimiter = config.aiRateLimiter(provider(null));
        EphemeralStateStore stateStore = config.ephemeralStateStore(provider(null));
        IdGenerator idGenerator = config.idGenerator();
        AiAssistantProperties properties = new AiAssistantProperties();
        properties.setAppName("分销管理系统 DMS");
        properties.setAssistantTools(List.of("order.search"));
        PromptTemplateProvider promptProvider = config.promptTemplateProvider(properties);
        SuggestionProvider suggestionProvider = config.suggestionProvider();
        AssistantChatService chatService = config.assistantChatService(
                properties,
                mock(AssistantSessionStore.class),
                mock(AssistantMessageStore.class),
                mock(KnowledgeSearchService.class),
                promptProvider,
                suggestionProvider,
                mock(OpenAiCompatClient.class),
                rateLimiter,
                mock(PiiSanitizer.class),
                new AiToolRegistry(List.of()),
                idGenerator,
                new ObjectMapper().findAndRegisterModules());

        assertThat(principalResolver).isInstanceOf(DmsPrincipalResolver.class);
        assertThat(rateLimiter).isInstanceOf(DmsAiRateLimiter.class);
        assertThat(stateStore).isInstanceOf(DmsEphemeralStateStore.class);
        assertThat(idGenerator).isInstanceOf(DmsIdGenerator.class);
        assertThat(promptProvider).isInstanceOf(DmsPromptTemplateProvider.class);
        assertThat(suggestionProvider).isInstanceOf(DmsSuggestionProvider.class);
        assertThat(chatService).isInstanceOf(DmsAssistantChatService.class);
        assertThat(properties.getAssistantTools()).isEmpty();
    }

    @Test
    void usesRedissonWhenClientAvailable() {
        RedissonClient redissonClient = mock(RedissonClient.class);

        assertThat(config.aiRateLimiter(provider(redissonClient))).isInstanceOf(DmsAiRateLimiter.class);
        assertThat(config.ephemeralStateStore(provider(redissonClient))).isInstanceOf(DmsEphemeralStateStore.class);
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<RedissonClient> provider(RedissonClient client) {
        ObjectProvider<RedissonClient> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(client);
        return provider;
    }
}
