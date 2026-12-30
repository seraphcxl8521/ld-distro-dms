package com.ld.dms.app.security;

import com.ld.dms.agent.security.DmsAgentTenantInterceptor;
import com.ld.dms.agent.security.DmsAgentTokenAuthenticator;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 外部智能体入口（/mcp、/api/agent/tools/**）宿主拦截器装配，距 kit MCP 控制器之前暴露停用租户 403/40302。
 */
@Configuration
public class DmsAgentWebMvcConfig implements WebMvcConfigurer {

    private static final String[] AGENT_PATTERNS = {"/mcp", "/mcp/**", "/api/agent/tools/**"};

    private final DmsAgentTokenAuthenticator tokenAuthenticator;

    public DmsAgentWebMvcConfig(DmsAgentTokenAuthenticator tokenAuthenticator) {
        this.tokenAuthenticator = tokenAuthenticator;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new DmsAgentTenantInterceptor(tokenAuthenticator))
                .addPathPatterns(AGENT_PATTERNS);
    }
}
