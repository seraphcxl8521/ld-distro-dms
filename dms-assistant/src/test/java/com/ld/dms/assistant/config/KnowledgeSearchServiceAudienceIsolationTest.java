package com.ld.dms.assistant.config;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader.KnowledgeBundle;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeSearchServiceAudienceIsolationTest {

    private static final String TENANT_QUESTION = "清退分销商前需要满足哪些前置条件？";

    @Test
    void platformPrincipalOnlySeesPlatformRoutes() {
        KnowledgeSearchService service = serviceWithFixture();

        PrincipalContext platform = new PrincipalContext("0", "1", "PLATFORM",
                Set.of("PLATFORM_ADMIN"), Map.of(), false, PrincipalContext.ActorType.HUMAN);
        List<String> paths = service.permittedRoutes(platform).stream()
                .map(KnowledgeModels.Route::path)
                .toList();

        assertThat(paths).containsExactly("/platform/admins", "/platform/tenants");
        assertThat(paths).noneMatch(path -> path.startsWith("/tenant/"));
    }

    @Test
    void platformPrincipalSearchDoesNotHitTenantChunks() {
        KnowledgeSearchService service = serviceWithFixture();

        PrincipalContext tenant = new PrincipalContext("7", "7001", "TENANT",
                Set.of("settlement:account:read"), Map.of(), false, PrincipalContext.ActorType.HUMAN);
        assertThat(service.searchTop(tenant, TENANT_QUESTION, null, 10))
                .anyMatch(hit -> hit.chunk().id().equals("settlement#1"));

        PrincipalContext platform = new PrincipalContext("0", "1", "PLATFORM",
                Set.of("PLATFORM_ADMIN"), Map.of(), false, PrincipalContext.ActorType.HUMAN);
        assertThat(service.searchTop(platform, TENANT_QUESTION, null, 10))
                .noneMatch(hit -> hit.chunk().audience().contains("TENANT"));
    }

    private static KnowledgeSearchService serviceWithFixture() {
        List<KnowledgeModels.Route> routes = List.of(
                new KnowledgeModels.Route("/platform/tenants", "租户管理", "platform",
                        List.of("PLATFORM_ADMIN"), List.of("PLATFORM"), List.of(), false),
                new KnowledgeModels.Route("/platform/admins", "平台管理员", "platform",
                        List.of("PLATFORM_ADMIN"), List.of("PLATFORM"), List.of(), false),
                new KnowledgeModels.Route("/tenant/settlement/accounts", "结算账户", "settlement",
                        List.of("settlement:account:read"), List.of("TENANT"), List.of(), false),
                new KnowledgeModels.Route("/tenant/system/users", "用户管理", "system",
                        List.of("system:user:read"), List.of("TENANT"), List.of(), false),
                new KnowledgeModels.Route("/tenant/workbench", "工作台", "workbench",
                        List.of(), List.of("TENANT"), List.of(), false)
        );
        List<KnowledgeModels.Chunk> chunks = List.of(
                new KnowledgeModels.Chunk("settlement#1", "settlement", "结算管理", "section-1",
                        "分销商清退", "settlement", "help", 3,
                        "清退分销商前需要满足结清白条与保证金返还等前置条件。", List.of("TENANT")),
                new KnowledgeModels.Chunk("platform#1", "platform", "平台租户治理", "section-1",
                        "开通租户", "platform", "help", 3,
                        "平台超级管理员可以在租户管理中开通新租户。", List.of("PLATFORM"))
        );
        KnowledgeBundle bundle = new KnowledgeBundle(
                null, chunks, routes, List.of(), List.of(), List.of(), "{}", false);
        KnowledgeBundleLoader loader = new KnowledgeBundleLoader(new ObjectMapper(), new AiAssistantProperties()) {
            @Override
            public KnowledgeBundle bundle() {
                return bundle;
            }
        };
        return new KnowledgeSearchService(loader);
    }
}
