package com.ld.dms.agent.config;

import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthModels;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GrantViewIdStringMixinTest {

    @Test
    void grantViewIdSerializesAsJsonStringWithoutAffectingOtherFields() throws Exception {
        DmsAgentOAuthConfig config = new DmsAgentOAuthConfig(new AgentOAuthProperties());
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        config.grantViewIdStringCustomizer().customize(builder);
        ObjectMapper objectMapper = builder.build();

        OAuthModels.GrantView view = new OAuthModels.GrantView(
                2138183355545260034L,
                "client-1",
                "DMS Client",
                List.of("openid", "profile"),
                Map.of("tenant", List.of("1")),
                "ACTIVE",
                "2026-12-30T00:00:00Z",
                null,
                null,
                null);

        String json = objectMapper.writeValueAsString(view);
        JsonNode node = objectMapper.readTree(json);

        assertThat(json).contains("\"id\":\"2138183355545260034\"");
        assertThat(node.get("id").isTextual()).isTrue();
        assertThat(node.get("clientId").asText()).isEqualTo("client-1");
        assertThat(node.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(node.get("scopes").toString()).isEqualTo("[\"openid\",\"profile\"]");
        assertThat(node.get("resourceScopes").get("tenant").toString()).isEqualTo("[\"1\"]");
    }
}
