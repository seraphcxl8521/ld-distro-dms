package com.ld.dms.assistant.prompt;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DmsPromptAndSuggestionTest {

    @Test
    void systemPromptInjectsDmsTerminologyAndSecurityBoundaries() {
        DmsPromptTemplateProvider provider = new DmsPromptTemplateProvider(new AiAssistantProperties());
        PrincipalContext principal = new PrincipalContext("7", "7001", "TENANT",
                Set.of("ord:order:read"), Map.of(), false, PrincipalContext.ActorType.HUMAN);
        KnowledgeModels.Route route = new KnowledgeModels.Route("/tenant/orders", "分销订单", "order",
                List.of("ord:order:read"), List.of("TENANT"), List.of("分销订单的归因快照在什么时候固化？"), false);
        KnowledgeModels.Chunk chunk = new KnowledgeModels.Chunk("order-1", "order", "订单手册",
                "section-1", "归因快照", "order", "help", 3, "归因快照在订单创建瞬间固化。", List.of("TENANT"));

        String prompt = provider.buildSystemPrompt(new PromptTemplateProvider.PromptContext(
                null, "/tenant/orders", principal, null, null, List.of(route), List.of(chunk)));

        assertThat(prompt).contains(
                "分销管理系统 DMS",
                "Grounded-only",
                "归因快照",
                "结算账户",
                "待抵扣欠款",
                "L0",
                "TENANT 通道",
                "PLATFORM 通道",
                "ord:order:read",
                "分销订单 /tenant/orders",
                "归因快照在订单创建瞬间固化",
                provider.privacyHint());
        assertThat(provider.notCoveredMessage()).contains("移线");
        assertThat(provider.offlineSuffix()).contains("离线检索");
        assertThat(provider.streamErrorMessage()).isEqualTo("帮助助手暂时无法回答，请稍后重试。");
    }

    @Test
    void suggestionsFollowAudienceAndCurrentRoute() {
        DmsSuggestionProvider provider = new DmsSuggestionProvider();
        PrincipalContext tenant = new PrincipalContext("7", "7001", "TENANT",
                Set.of("ord:order:read"), Map.of(), false, PrincipalContext.ActorType.HUMAN);
        PrincipalContext platform = new PrincipalContext("0", "1", "PLATFORM",
                Set.of("PLATFORM_ADMIN"), Map.of(), false, PrincipalContext.ActorType.HUMAN);

        List<String> settlement = provider.suggestedQuestions(tenant, "/tenant/settlement/withdrawals", List.of());
        List<String> platformTenants = provider.suggestedQuestions(platform, "/platform/tenants", List.of());
        List<String> platformAdmins = provider.suggestedQuestions(platform, "/platform/admins", List.of());
        List<String> tenantDefault = provider.suggestedQuestions(tenant, "/tenant/workbench", List.of());

        assertThat(settlement).first().isEqualTo("结算账户的可提现余额和冻结余额有什么区别？");
        assertThat(settlement).hasSizeBetween(3, 5);
        assertThat(platformTenants).first().isEqualTo("怎么开通一个新租户？");
        assertThat(platformTenants).hasSizeBetween(3, 5);
        assertThat(platformAdmins).contains("怎么新增平台超级管理员？");
        assertThat(tenantDefault).isNotEmpty();
        assertThat(platformTenants).doesNotContain("分销商入驻审核怎么操作？");
        assertThat(settlement).doesNotContain("怎么开通一个新租户？");
    }
}
