package com.ld.dms.agent.security;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.security.AiAuditSink;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.cxl.ai.copilot.mcp.autoconfigure.AgentMcpProperties;
import com.cxl.ai.copilot.mcp.gateway.AgentToolExecutionService;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.cxl.ai.copilot.mcp.security.AgentGrantActivityRecorder;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 覆写 kit 的 AgentToolExecutionService：MCP 与 REST 工具可见列表查询及执行前后
 * 统一绑定 TenantContext.runInTenant(tenantId, ...)，退出时无条件恢复/清理。
 */
@Component
public class DmsAgentToolExecutionService extends AgentToolExecutionService {

    public DmsAgentToolExecutionService(AgentMcpProperties properties,
                                        AiToolRegistry toolRegistry,
                                        PiiSanitizer piiSanitizer,
                                        AiRateLimiter rateLimiter,
                                        AiAuditSink auditSink,
                                        ObjectMapper objectMapper,
                                        AgentGrantActivityRecorder grantActivityRecorder) {
        super(properties, toolRegistry, piiSanitizer, rateLimiter, auditSink, objectMapper,
                grantActivityRecorder);
    }

    @Override
    public List<AiTool> listVisibleTools(AgentTokenAuthenticator.AuthenticatedAgent agent) {
        return runInAgentTenant(agent, () -> super.listVisibleTools(agent));
    }

    @Override
    public ToolExecutionResult invoke(AgentTokenAuthenticator.AuthenticatedAgent agent,
                                      String toolName, Map<String, Object> arguments) {
        try {
            return runInAgentTenant(agent, () -> super.invoke(agent, toolName, arguments));
        } catch (BusinessException ex) {
            throw new AiException(ex.getErrorCode().httpStatus(), ex.getMessage());
        }
    }

    private <T> T runInAgentTenant(AgentTokenAuthenticator.AuthenticatedAgent agent, Supplier<T> action) {
        if (agent == null || agent.principal() == null) {
            return action.get();
        }
        long tenantId;
        try {
            tenantId = Long.parseLong(agent.principal().tenantId());
        } catch (RuntimeException ex) {
            return action.get();
        }
        if (tenantId <= 0) {
            return action.get();
        }
        return TenantContext.runInTenant(tenantId, action);
    }
}
