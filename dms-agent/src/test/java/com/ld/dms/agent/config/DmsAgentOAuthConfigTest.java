package com.ld.dms.agent.config;

import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.store.OAuthClientStore;
import com.cxl.ai.copilot.oauth.store.OAuthGrantStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.agent.scope.DmsResourceScopeCatalogProvider;
import com.ld.dms.agent.scope.DmsWorkspaceMetaProvider;
import com.ld.dms.agent.store.OAuthClientMapper;
import com.ld.dms.agent.store.OAuthGrantMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DmsAgentOAuthConfigTest {

    @Test
    void configAlignsAdminAuthorityAndProvidesHostStoreBeans() {
        AgentOAuthProperties properties = new AgentOAuthProperties();
        DmsAgentOAuthConfig config = new DmsAgentOAuthConfig(properties);

        assertThat(properties.getAdminAuthority()).isEqualTo("iam:user:write");
        assertThat(config.dmsOAuthClientStore(mock(OAuthClientMapper.class), new ObjectMapper()))
                .isInstanceOf(OAuthClientStore.class);
        assertThat(config.dmsOAuthGrantStore(mock(OAuthGrantMapper.class), new ObjectMapper()))
                .isInstanceOf(OAuthGrantStore.class);
        assertThat(config.dmsResourceScopeCatalogProvider()).isInstanceOf(DmsResourceScopeCatalogProvider.class);
        assertThat(config.dmsWorkspaceMetaProvider(mock(TenantQueryFacade.class)))
                .isInstanceOf(DmsWorkspaceMetaProvider.class);
    }
}
