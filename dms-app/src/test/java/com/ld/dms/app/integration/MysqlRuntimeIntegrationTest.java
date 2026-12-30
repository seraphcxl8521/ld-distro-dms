package com.ld.dms.app.integration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 真实 MySQL 8.0 + Redis + Flyway + Spring Boot 运行期集成测试。
 * 由 {@code make verify-integration} 触发（依赖 {@code make demo-up} 拉起的本地容器）。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MysqlRuntimeIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void flywayMigrationAndPhysicalSchemaMatchBaselineInRealMysql8() {
        Integer flywayV1Success = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = ? AND success = ?",
                Integer.class, "1", 1);
        assertThat(flywayV1Success).isEqualTo(1);

        List<Map<String, Object>> tables = jdbcTemplate.queryForList(
                "SELECT table_name, engine, table_collation FROM information_schema.tables " +
                        "WHERE table_schema = DATABASE() AND table_name <> ? ORDER BY table_name",
                "flyway_schema_history");
        assertThat(tables).hasSize(27);
        assertThat(tables).allSatisfy(row -> {
            assertThat(row.get("ENGINE")).isEqualTo("InnoDB");
            assertThat(row.get("TABLE_COLLATION")).isEqualTo("utf8mb4_0900_ai_ci");
        });

        Integer foreignKeyCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.table_constraints " +
                        "WHERE table_schema = DATABASE() AND constraint_type = ?",
                Integer.class, "FOREIGN KEY");
        assertThat(foreignKeyCount).isZero();
    }

    @Test
    void stlAccountNonNegativeCheckConstraintIsEnforcedByMysql8() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO stl_account (id, tenant_id, distributor_id, frozen_amount, withdrawable_amount, " +
                        "pending_withdraw_amount, arrears_amount, version, status) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                999999901L, 1L, 999999901L, -1L, 0L, 0L, 0L, 0, "NORMAL"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_stl_account_balance_non_negative");
    }

    @Test
    void healthProbesAndOpenApiDocsRespond200WithTraceId() {
        ResponseEntity<String> liveness = restTemplate.getForEntity("/internal/health/liveness", String.class);
        assertThat(liveness.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(liveness.getHeaders().getFirst("X-Trace-Id")).isNotBlank();
        assertThat(liveness.getBody()).contains("\"status\":\"UP\"");

        ResponseEntity<String> readiness = restTemplate.getForEntity("/internal/health/readiness", String.class);
        assertThat(readiness.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readiness.getBody()).contains("\"status\":\"READY\"");

        ResponseEntity<String> actuatorHealth = restTemplate.getForEntity("/actuator/health", String.class);
        assertThat(actuatorHealth.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(actuatorHealth.getBody()).contains("\"status\":\"UP\"");

        ResponseEntity<String> openApi = restTemplate.getForEntity("/v3/api-docs", String.class);
        assertThat(openApi.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(openApi.getBody()).contains("ld-distro-dms API");
    }
}
