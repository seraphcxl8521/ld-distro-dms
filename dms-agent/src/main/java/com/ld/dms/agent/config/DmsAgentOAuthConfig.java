package com.ld.dms.agent.config;

import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiAuditSink;
import com.cxl.ai.copilot.oauth.api.AgentGrantController;
import com.cxl.ai.copilot.oauth.api.OAuthAuthorizationController;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthModels;
import com.cxl.ai.copilot.oauth.service.OAuthAuthorizationService;
import com.cxl.ai.copilot.oauth.store.OAuthClientStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.agent.scope.DmsResourceScopeCatalogProvider;
import com.ld.dms.agent.scope.DmsWorkspaceMetaProvider;
import com.ld.dms.agent.store.DmsOAuthClientStore;
import com.ld.dms.agent.store.DmsOAuthGrantStore;
import com.ld.dms.agent.store.OAuthClientMapper;
import com.ld.dms.agent.store.OAuthGrantMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * dms-agent OAuth 存储、5 域目录与授权控制器装配：
 * 宿主 Store Bean 覆盖 kit 默认 JdbcClient / InMemory 存储，授权管理仅面向 TENANT 通道。
 */
@Configuration
public class DmsAgentOAuthConfig {

    public DmsAgentOAuthConfig(AgentOAuthProperties oauthProperties) {
        // kit 默认管理员权限码为 ADMIN，对齐 DMS 租户账号管理权限点（读/写权限由宿主控制器判定）。
        oauthProperties.setAdminAuthority(DmsAgentDomains.PERMISSION_ADMIN_WRITE);
    }

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer grantViewIdStringCustomizer() {
        return builder -> builder.mixIn(OAuthModels.GrantView.class, GrantViewIdStringMixin.class);
    }

    @Bean
    public DmsOAuthClientStore dmsOAuthClientStore(OAuthClientMapper clientMapper, ObjectMapper objectMapper) {
        return new DmsOAuthClientStore(clientMapper, objectMapper);
    }

    @Bean
    public DmsOAuthGrantStore dmsOAuthGrantStore(OAuthGrantMapper grantMapper, ObjectMapper objectMapper) {
        return new DmsOAuthGrantStore(grantMapper, objectMapper);
    }

    @Bean
    public DmsResourceScopeCatalogProvider dmsResourceScopeCatalogProvider() {
        return new DmsResourceScopeCatalogProvider();
    }

    @Bean
    public DmsWorkspaceMetaProvider dmsWorkspaceMetaProvider(TenantQueryFacade tenantQueryFacade) {
        return new DmsWorkspaceMetaProvider(tenantQueryFacade);
    }

    @Bean
    public AgentGrantController dmsAgentGrantController(OAuthAuthorizationService authorizationService,
                                                        AiAuditSink auditSink,
                                                        PrincipalResolver principalResolver,
                                                        AgentOAuthProperties properties,
                                                        DmsOAuthGrantStore grantStore,
                                                        OAuthClientStore clientStore) {
        return new DmsAgentGrantController(authorizationService, auditSink, principalResolver,
                properties, grantStore, clientStore);
    }

    @Bean
    public OAuthAuthorizationController dmsOAuthAuthorizationController(OAuthAuthorizationService authorizationService,
                                                                       AgentOAuthProperties properties,
                                                                       PrincipalResolver principalResolver,
                                                                       ObjectMapper objectMapper) {
        return new DmsOAuthAuthorizationController(authorizationService, properties, principalResolver,
                objectMapper);
    }
}
