package com.ld.dms.common.audit;

import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityAuditLoggerTest {

    @AfterEach
    void tearDown() {
        SecurityAuditLogger.clearSink();
        TenantContext.clear();
    }

    @Test
    void formatIncludesAllFieldsAndFallsBackToTenantContext() {
        TenantContext.setTenantId(12L);
        SecurityAuditEvent event = new SecurityAuditEvent(
                "trace-1", "tenant", null, 99L, "VIEW_PLAIN_MOBILE", "DISTRIBUTOR", "1001",
                "SUCCESS", "10.0.0.1", "masked mobile=138****1234");

        String line = SecurityAuditLogger.format(event);

        assertThat(line)
                .contains("\"traceId\":\"trace-1\"")
                .contains("\"channel\":\"tenant\"")
                .contains("\"tenantId\":12")
                .contains("\"operatorId\":99")
                .contains("\"action\":\"VIEW_PLAIN_MOBILE\"")
                .contains("\"targetType\":\"DISTRIBUTOR\"")
                .contains("\"targetId\":\"1001\"")
                .contains("\"result\":\"SUCCESS\"")
                .contains("\"clientIp\":\"10.0.0.1\"")
                .contains("\"detail\":\"masked mobile=138****1234\"");
    }

    @Test
    void escapesSpecialCharactersAndWritesWithAuditLoggerName() {
        SecurityAuditEvent event = new SecurityAuditEvent(
                "t-2", "platform", 0L, null, "EXPORT", "ORDER", "1",
                "FAIL", "127.0.0.1", "line1\n\"quoted\"\\x");

        String line = SecurityAuditLogger.format(event);

        assertThat(line).contains("\"tenantId\":0").contains("\"operatorId\":null");
        assertThat(line).contains("\"detail\":\"line1\\n\\\"quoted\\\"\\\\x\"");
        assertThat(line).doesNotContain("\n");

        SecurityAuditLogger.log(event);
    }

    @Test
    void usesDedicatedSecurityAuditLogger() {
        assertThat(SecurityAuditLogger.LOGGER_NAME).isEqualTo("SECURITY_AUDIT");
    }

    @Test
    void notifiesSinkWithResolvedEventAndSwallowsSinkFailure() {
        List<SecurityAuditEvent> captured = new ArrayList<>();
        SecurityAuditLogger.setSink(captured::add);
        TenantContext.setTenantId(12L);
        SecurityAuditEvent event = new SecurityAuditEvent(
                null, "tenant", null, 99L, "TENANT_LOGIN", "USER", "99",
                "SUCCESS", "10.0.0.1", "tenantCode=DEMO_TENANT");

        SecurityAuditLogger.log(event);

        assertThat(captured).hasSize(1);
        assertThat(captured.get(0).tenantId()).isEqualTo(12L);
        assertThat(captured.get(0).action()).isEqualTo("TENANT_LOGIN");

        SecurityAuditLogger.setSink(e -> {
            throw new IllegalStateException("db down");
        });
        SecurityAuditLogger.log(event);
    }
}
