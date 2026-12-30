package com.ld.dms.app.integration;

import com.ld.dms.app.audit.AuditLogItemView;
import com.ld.dms.app.audit.AuditLogQuery;
import com.ld.dms.app.audit.AuditLogQueryService;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 操作日志真实 MySQL 8.0 + Redis 集成测试：
 * 验证审计表存在、SecurityAuditLogger → AuditLogSink 落库与租户隔离查询。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuditLogMysqlRedisIntegrationTest {

    private static final long TENANT_A = 900001L;
    private static final long TENANT_B = 900002L;
    private static final long OPERATOR_ID = 10002L;

    @Autowired
    private AuditLogQueryService auditLogQueryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        jdbcTemplate.update("DELETE FROM cmn_audit_log WHERE tenant_id IN (?, ?)", TENANT_A, TENANT_B);
    }

    @Test
    void auditEventPersistedWithTenantIsolation() {
        Integer auditTableCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = DATABASE() AND table_name = 'cmn_audit_log'",
                Integer.class);
        assertThat(auditTableCount).isEqualTo(1);

        TenantContext.setTenantId(TENANT_A);
        SecurityAuditLogger.log(new SecurityAuditEvent(
                "trace-audit-it", "tenant", null, OPERATOR_ID, "IT_AUDIT_ACTION", "USER", "10002",
                "SUCCESS", "127.0.0.1", "detail=integration"));
        TenantContext.clear();

        PageResult<AuditLogItemView> pageA = auditLogQueryService.pageTenantLogs(TENANT_A,
                new AuditLogQuery(null, "tenant", "IT_AUDIT", "SUCCESS", null, null,
                        "createdAt", "DESC", 1, 20), false);
        assertThat(pageA.items()).hasSize(1);
        AuditLogItemView view = pageA.items().get(0);
        assertThat(view.channel()).isEqualTo("tenant");
        assertThat(view.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(view.action()).isEqualTo("IT_AUDIT_ACTION");
        assertThat(view.targetType()).isEqualTo("USER");
        assertThat(view.targetId()).isEqualTo("10002");
        assertThat(view.result()).isEqualTo("SUCCESS");
        assertThat(view.clientIp()).isEqualTo("127.0.0.1");
        assertThat(view.detail()).isEqualTo("detail=integration");
        assertThat(view.traceId()).isEqualTo("trace-audit-it");
        assertThat(view.createdAt()).isNotNull();

        PageResult<AuditLogItemView> pageB = auditLogQueryService.pageTenantLogs(TENANT_B,
                new AuditLogQuery(null, null, null, null, null, null, null, null, 1, 20), false);
        assertThat(pageB.items()).isEmpty();
    }
}
