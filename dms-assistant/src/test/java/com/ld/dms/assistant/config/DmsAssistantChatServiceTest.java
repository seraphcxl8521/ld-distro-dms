package com.ld.dms.assistant.config;

import com.cxl.ai.copilot.assistant.api.AssistantModels;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.core.llm.OpenAiCompatClient;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.assistant.prompt.DmsPromptTemplateProvider;
import com.ld.dms.assistant.prompt.DmsSuggestionProvider;
import com.ld.dms.assistant.spi.DmsIdGenerator;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DmsAssistantChatServiceTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void bindsTenantContextOnStreamingWorkerThreadForTenantChannel() throws Exception {
        assertObservedTenantContext(new PrincipalContext("7", "7001", "TENANT",
                Set.of("ord:order:read"), Map.of(), false, PrincipalContext.ActorType.HUMAN), 7L);
    }

    @Test
    void bindsPlatformTenantContextOnStreamingWorkerThreadForPlatformChannel() throws Exception {
        assertObservedTenantContext(new PrincipalContext("0", "1", "PLATFORM",
                Set.of("PLATFORM_ADMIN"), Map.of(), false, PrincipalContext.ActorType.HUMAN), 0L);
    }

    private void assertObservedTenantContext(PrincipalContext principal, long expectedTenantId) throws Exception {
        AssistantSessionStore sessionStore = mock(AssistantSessionStore.class);
        AssistantMessageStore messageStore = mock(AssistantMessageStore.class);
        KnowledgeSearchService searchService = mock(KnowledgeSearchService.class);
        OpenAiCompatClient llmClient = mock(OpenAiCompatClient.class);
        when(llmClient.isConfigured()).thenReturn(false);
        when(searchService.search(any(), any(), any(), anyInt(), any()))
                .thenReturn(new KnowledgeModels.SearchResult(List.of(), "BM25"));

        AiAssistantProperties properties = new AiAssistantProperties();
        PromptTemplateProvider promptProvider = new DmsPromptTemplateProvider(properties);
        SuggestionProvider suggestionProvider = new DmsSuggestionProvider();
        DmsAssistantChatService chatService = new DmsAssistantChatService(
                properties,
                sessionStore,
                messageStore,
                searchService,
                promptProvider,
                suggestionProvider,
                llmClient,
                mock(AiRateLimiter.class),
                mock(PiiSanitizer.class),
                new AiToolRegistry(List.of()),
                new DmsIdGenerator(),
                new ObjectMapper().findAndRegisterModules());

        List<Long> observedTenantIds = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger saves = new AtomicInteger();
        CountDownLatch saved = new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation -> {
            observedTenantIds.add(TenantContext.getTenantId());
            if (saves.incrementAndGet() == 2) {
                saved.countDown();
            }
            return null;
        }).when(messageStore).save(any());

        chatService.streamChat(principal, new AssistantModels.ChatRequest(null, "怎么调整分销商的上级？", "/tenant/distributors"));

        assertThat(saved.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(observedTenantIds).hasSize(2).containsOnly(expectedTenantId);
        assertThat(TenantContext.getTenantId()).isNull();
    }
}
