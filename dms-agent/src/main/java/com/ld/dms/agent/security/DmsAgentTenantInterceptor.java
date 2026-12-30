package com.ld.dms.agent.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 宿主侧 Agent 入口租户状态拦截器：kit MCP 控制器会吞掉鉴权异常并统一返回 401，
 * 因此在其之前对 /mcp 与 /api/agent/tools/** 的合法 Agent Token 校验租户状态；
 * 停用租户抛出 TENANT_SUSPENDED(403/40302)，其余无效凭据仍由下游返回 401。
 */
public class DmsAgentTenantInterceptor implements HandlerInterceptor {

    private final DmsAgentTokenAuthenticator tokenAuthenticator;

    public DmsAgentTenantInterceptor(DmsAgentTokenAuthenticator tokenAuthenticator) {
        this.tokenAuthenticator = tokenAuthenticator;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return true;
        }
        tokenAuthenticator.rejectSuspendedTenant(header.substring(7).trim());
        return true;
    }
}
