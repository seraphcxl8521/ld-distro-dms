package com.ld.dms.app.security;

import com.ld.dms.agent.security.DmsAgentTenantInterceptor;
import com.ld.dms.agent.security.DmsAgentTokenAuthenticator;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DmsAgentWebMvcConfigTest {

    @Test
    void registersTenantInterceptorForMcpAndAgentToolRoutes() {
        ExposedInterceptorRegistry registry = new ExposedInterceptorRegistry();

        new DmsAgentWebMvcConfig(mock(DmsAgentTokenAuthenticator.class)).addInterceptors(registry);

        List<Object> interceptors = registry.ordered();
        assertThat(interceptors).hasSize(1);
        MappedInterceptor mapped = (MappedInterceptor) interceptors.get(0);
        assertThat(mapped.getInterceptor()).isInstanceOf(DmsAgentTenantInterceptor.class);
        assertThat(mapped.getIncludePathPatterns())
                .containsExactly("/mcp", "/mcp/**", "/api/agent/tools/**");
    }

    private static final class ExposedInterceptorRegistry extends InterceptorRegistry {
        @SuppressWarnings("unchecked")
        List<Object> ordered() {
            return (List<Object>) (List<?>) getInterceptors();
        }
    }
}
