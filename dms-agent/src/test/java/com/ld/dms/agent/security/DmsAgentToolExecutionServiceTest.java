package com.ld.dms.agent.security;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.InMemoryRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.autoconfigure.AgentMcpProperties;
import com.cxl.ai.copilot.mcp.gateway.AgentToolExecutionService;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DmsAgentToolExecutionServiceTest {

    private final AtomicLong seenTenantId = new AtomicLong(-1L);

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private DmsAgentToolExecutionService service() {
        AiTool tool = new AiTool() {
            @Override
            public String name() {
                return "dms_echo_tenant";
            }

            @Override
            public String title() {
                return "Echo tenant";
            }

            @Override
            public String description() {
                return "Test tool reading TenantContext";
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
                long tenantId = TenantContext.requireTenantId();
                seenTenantId.set(tenantId);
                if (Boolean.TRUE.equals(arguments.get("fail"))) {
                    throw new IllegalStateException("boom");
                }
                return Map.of("tenantId", tenantId, "actorType", context.principal().actorType().name());
            }
        };
        AgentMcpProperties properties = new AgentMcpProperties();
        AiToolRegistry registry = new AiToolRegistry(List.of(tool));
        PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());
        return new DmsAgentToolExecutionService(properties, registry, sanitizer,
                new InMemoryRateLimiter(), (p, a, t, s, l, m) -> { }, new ObjectMapper(),
                (tenantId, grantId) -> { });
    }

    private AgentTokenAuthenticator.AuthenticatedAgent agent() {
        PrincipalContext principal = new PrincipalContext("10", "20", "TENANT",
                Set.of("order:read"), Map.of("domains", Set.of("order")), false,
                PrincipalContext.ActorType.AGENT);
        return new AgentTokenAuthenticator.AuthenticatedAgent(principal, "client-a", "77");
    }

    @Test
    void bindsTenantContextDuringInvokeAndRestoresPreviousScope() {
        DmsAgentToolExecutionService service = service();
        TenantContext.setTenantId(99L);

        ToolExecutionResult result = service.invoke(agent(), "dms_echo_tenant", Map.of());

        assertThat(result.success()).isTrue();
        assertThat(seenTenantId.get()).isEqualTo(10L);
        assertThat(result.data()).isEqualTo(Map.of("tenantId", 10L, "actorType", "AGENT"));
        assertThat(TenantContext.getTenantId()).isEqualTo(99L);
    }

    @Test
    void clearsTenantContextEvenWhenToolThrows() {
        DmsAgentToolExecutionService service = service();

        assertThatThrownBy(() -> service.invoke(agent(), "dms_echo_tenant", Map.of("fail", true)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(seenTenantId.get()).isEqualTo(10L);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void listsVisibleToolsWithinTenantScopeAndCleansUp() {
        DmsAgentToolExecutionService service = service();

        List<AiTool> tools = service.listVisibleTools(agent());

        assertThat(tools).extracting(AiTool::name).containsExactly("dms_echo_tenant");
        assertThat(TenantContext.getTenantId()).isNull();
    }
}
