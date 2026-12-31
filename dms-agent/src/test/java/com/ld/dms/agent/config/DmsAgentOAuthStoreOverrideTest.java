package com.ld.dms.agent.config;

import com.cxl.ai.copilot.oauth.api.AgentGrantController;
import com.cxl.ai.copilot.oauth.api.OAuthAuthorizationController;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthAutoConfiguration;
import com.cxl.ai.copilot.oauth.scope.ResourceScopeCatalogProvider;
import com.cxl.ai.copilot.oauth.scope.WorkspaceMetaProvider;
import com.cxl.ai.copilot.oauth.store.OAuthClientStore;
import com.cxl.ai.copilot.oauth.store.OAuthGrantStore;
import com.cxl.ai.copilot.runtime.autoconfigure.AiRuntimeAutoConfiguration;
import com.ld.dms.agent.scope.DmsResourceScopeCatalogProvider;
import com.ld.dms.agent.scope.DmsWorkspaceMetaProvider;
import com.ld.dms.agent.store.DmsOAuthClientStore;
import com.ld.dms.agent.store.DmsOAuthGrantStore;
import com.ld.dms.agent.store.OAuthClientMapper;
import com.ld.dms.agent.store.OAuthGrantMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DmsAgentOAuthStoreOverrideTest {

    @Test
    void hostBeansOverrideKitDefaultStoresAndControllers() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(JdbcClient.class, () -> mock(JdbcClient.class));
            context.registerBean(OAuthClientMapper.class, () -> mock(OAuthClientMapper.class));
            context.registerBean(OAuthGrantMapper.class, () -> mock(OAuthGrantMapper.class));
            context.registerBean(TenantQueryFacade.class, () -> mock(TenantQueryFacade.class));
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",
                    Map.of("cxl.ai.oauth.jwt-secret", "unit-test-only-jwt-secret-value-32b")));
            context.register(DmsAgentOAuthConfig.class, AgentOAuthAutoConfiguration.class,
                    AiRuntimeAutoConfiguration.class);
            context.refresh();

            assertThat(context.getBean(OAuthClientStore.class)).isInstanceOf(DmsOAuthClientStore.class);
            assertThat(context.getBean(OAuthGrantStore.class)).isInstanceOf(DmsOAuthGrantStore.class);
            assertThat(context.getBean(ResourceScopeCatalogProvider.class))
                    .isInstanceOf(DmsResourceScopeCatalogProvider.class);
            assertThat(context.getBean(WorkspaceMetaProvider.class)).isInstanceOf(DmsWorkspaceMetaProvider.class);
            assertThat(context.getBean(AgentGrantController.class)).isInstanceOf(DmsAgentGrantController.class);
            assertThat(context.getBean(OAuthAuthorizationController.class))
                    .isInstanceOf(DmsOAuthAuthorizationController.class);
        }
    }
}
