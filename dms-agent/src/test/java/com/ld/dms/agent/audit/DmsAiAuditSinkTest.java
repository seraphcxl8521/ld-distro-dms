package com.ld.dms.agent.audit;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DmsAiAuditSinkTest {

    private final List<SecurityAuditEvent> events = new ArrayList<>();
    private DmsAiAuditSink sink;
    private PrincipalContext principal;

    @BeforeEach
    void setUp() {
        SecurityAuditLogger.setSink(events::add);
        sink = new DmsAiAuditSink(new PiiSanitizer(new ObjectMapper()));
        principal = new PrincipalContext("10", "20", "TENANT", Set.of("order:read"),
                Map.of(), false, PrincipalContext.ActorType.AGENT);
    }

    @AfterEach
    void tearDown() {
        SecurityAuditLogger.clearSink();
    }

    @Test
    void recordsToolSuccessToAgentChannelWithSanitizedDetail() {
        sink.record(principal, "AGENT_TOOL_DMS_SEARCH_DISTRIBUTORS", "AGENT_TOOL", true, 42L,
                Map.of("clientId", "client-a", "grantId", "77",
                        "args", "{\"mobile\":\"13800138000\"}"));

        assertThat(events).hasSize(1);
        SecurityAuditEvent event = events.get(0);
        assertThat(event.channel()).isEqualTo("agent");
        assertThat(event.tenantId()).isEqualTo(10L);
        assertThat(event.operatorId()).isEqualTo(20L);
        assertThat(event.action()).isEqualTo("AGENT_TOOL_DMS_SEARCH_DISTRIBUTORS");
        assertThat(event.targetType()).isEqualTo("AGENT_TOOL");
        assertThat(event.result()).isEqualTo("SUCCESS");
        assertThat(event.detail())
                .contains("clientId=client-a", "grantId=77", "latencyMs=42", "138****8000")
                .doesNotContain("13800138000");
    }

    @Test
    void recordsGrantRevokedFailureWithGrantTarget() {
        sink.record(principal, "AGENT_GRANT_REVOKED", "OAUTH_GRANT", false, 0L,
                Map.of("grantId", 77L, "clientId", "client-a"));

        assertThat(events).hasSize(1);
        SecurityAuditEvent event = events.get(0);
        assertThat(event.channel()).isEqualTo("agent");
        assertThat(event.action()).isEqualTo("AGENT_GRANT_REVOKED");
        assertThat(event.targetType()).isEqualTo("OAUTH_GRANT");
        assertThat(event.targetId()).isEqualTo("77");
        assertThat(event.result()).isEqualTo("FAIL");
        assertThat(event.detail()).contains("clientId=client-a", "grantId=77", "latencyMs=0", "result=FAIL");
    }
}
