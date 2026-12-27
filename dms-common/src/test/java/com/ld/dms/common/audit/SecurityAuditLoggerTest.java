package com.ld.dms.common.audit;

import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityAuditLoggerTest {

    @AfterEach
    void tearDown() {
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
}
