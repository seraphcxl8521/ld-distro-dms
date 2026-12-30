package com.ld.dms.agent.api;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.web.ApiResponse;
import com.cxl.ai.copilot.mcp.autoconfigure.AgentMcpProperties;
import com.cxl.ai.copilot.mcp.gateway.AgentToolExecutionService;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DmsAgentToolRestControllerTest {

    private AgentTokenAuthenticator tokenAuthenticator;
    private AgentToolExecutionService executionService;
    private DmsAgentToolRestController controller;
    private AgentTokenAuthenticator.AuthenticatedAgent agent;

    @BeforeEach
    void setUp() {
        tokenAuthenticator = mock(AgentTokenAuthenticator.class);
        executionService = mock(AgentToolExecutionService.class);
        controller = new DmsAgentToolRestController(tokenAuthenticator, executionService,
                new AgentMcpProperties());
        PrincipalContext principal = new PrincipalContext("10", "20", "TENANT",
                Set.of("order:read"), Map.of("domains", Set.of("order")), false,
                PrincipalContext.ActorType.AGENT);
        agent = new AgentTokenAuthenticator.AuthenticatedAgent(principal, "client-a", "77");
    }

    private HttpServletRequest request(String authorization) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn(authorization);
        when(request.getScheme()).thenReturn("http");
        when(request.getServerName()).thenReturn("localhost");
        when(request.getServerPort()).thenReturn(8080);
        return request;
    }

    @Test
    void listsVisibleToolsForAuthenticatedAgent() {
        AiTool tool = new AiTool() {
            @Override
            public String name() {
                return "dms_search_orders";
            }

            @Override
            public String title() {
                return "Search orders";
            }

            @Override
            public String description() {
                return "Read-only order search";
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
            public Object execute(com.cxl.ai.copilot.core.tool.AiToolContext context,
                                  Map<String, Object> arguments) {
                return Map.of();
            }
        };
        when(tokenAuthenticator.authenticate("token-1")).thenReturn(java.util.Optional.of(agent));
        when(executionService.listVisibleTools(agent)).thenReturn(List.of(tool));

        ResponseEntity<?> response = controller.listTools(request("Bearer token-1"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        ApiResponse<?> body = (ApiResponse<?>) response.getBody();
        assertThat(body.code()).isZero();
        assertThat(body.data()).isEqualTo(List.of(new DmsAgentToolRestController.ToolView(
                "dms_search_orders", "Search orders", "Read-only order search", "L1_READ",
                "{\"type\":\"object\"}")));
    }

    @Test
    void invokesToolThroughSharedExecutionService() {
        when(tokenAuthenticator.authenticate("token-1")).thenReturn(java.util.Optional.of(agent));
        when(executionService.invoke(eq(agent), eq("dms_search_orders"), any()))
                .thenReturn(ToolExecutionResult.ok(Map.of("items", List.of())));

        ResponseEntity<?> response = controller.invoke("dms_search_orders",
                Map.of("page", 1), request("Bearer token-1"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        ApiResponse<?> body = (ApiResponse<?>) response.getBody();
        assertThat(body.data()).isEqualTo(ToolExecutionResult.ok(Map.of("items", List.of())));
    }

    @Test
    void rejectsMissingOrInvalidBearerTokenWithResourceMetadataHeader() {
        ResponseEntity<?> missing = controller.listTools(request(null));
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(missing.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer resource_metadata=\"http://localhost:8080/.well-known/oauth-protected-resource\"");

        when(tokenAuthenticator.authenticate("bad-token")).thenReturn(java.util.Optional.empty());
        ResponseEntity<?> invalid = controller.invoke("dms_search_orders", Map.of(),
                request("Bearer bad-token"));
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void propagatesSuspendedTenantBusinessExceptionForGlobalExceptionHandler() {
        when(tokenAuthenticator.authenticate("suspended-token"))
                .thenThrow(new BusinessException(ErrorCode.TENANT_SUSPENDED));

        assertThatThrownBy(() -> controller.listTools(request("Bearer suspended-token")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TENANT_SUSPENDED);
    }
}
