package com.ld.dms.app.arch;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 演示种子 SQL 静态门禁：覆盖订单、分润、结算等联调必需的业务单据，
 * 全部使用幂等写入，且不包含任何真实个人数据或密钥。
 */
class DemoSeedSqlTest {

    private static final Path REPO_ROOT = locateRepoRoot();
    private static final Path DEMO_SEED = REPO_ROOT.resolve(
            "dms-app/src/main/resources/db/demo/demo_seed.sql");
    private static final Pattern INSERT_IGNORE = Pattern.compile(
            "INSERT\\s+IGNORE\\s+INTO\\s+([a-zA-Z0-9_]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern RAW_INSERT = Pattern.compile(
            "INSERT\\s+INTO\\s+([a-zA-Z0-9_]+)", Pattern.CASE_INSENSITIVE);
    private static final List<String> REQUIRED_DEMO_TABLES = List.of(
            "ord_distribution_order",
            "ord_order_item",
            "ord_attribution_snapshot",
            "ord_reverse_order",
            "cms_commission_record",
            "cms_commission_reversal",
            "stl_ledger_entry",
            "stl_withdrawal_request",
            "stl_payout_order",
            "int_callback_log");
    private static final List<String> SENSITIVE_PATTERNS = List.of(
            "sk-", "Bearer ", "BEGIN PRIVATE KEY", "jdbc:mysql://", "password=");

    private static String sql;

    @BeforeAll
    static void load() throws IOException {
        sql = Files.readString(DEMO_SEED, StandardCharsets.UTF_8);
    }

    @Test
    void coversOrderCommissionAndSettlementTablesForFrontendIntegration() {
        for (String table : REQUIRED_DEMO_TABLES) {
            assertThat(sql).as("演示种子必须包含表 %s 的演示数据", table)
                    .containsIgnoringCase("INTO " + table + " ");
        }
    }

    @Test
    void allInsertsAreIdempotentInsertIgnore() {
        Matcher ignoreMatcher = INSERT_IGNORE.matcher(sql);
        int ignoreCount = 0;
        while (ignoreMatcher.find()) {
            ignoreCount++;
        }
        Matcher rawMatcher = RAW_INSERT.matcher(sql);
        int rawCount = 0;
        while (rawMatcher.find()) {
            rawCount++;
        }
        assertThat(ignoreCount).as("演示种子应使用 INSERT IGNORE 保证重复导入幂等").isGreaterThan(0);
        assertThat(rawCount).as("演示种子不应存在非幂等的裸 INSERT INTO").isZero();
    }

    @Test
    void doesNotContainRealSecretsOrProductionConnectionStrings() {
        for (String pattern : SENSITIVE_PATTERNS) {
            assertThat(sql).as("演示种子不得包含敏感内容：%s", pattern)
                    .doesNotContain(pattern);
        }
    }

    @Test
    void payoutOrdersHaveFailedSampleForRetryWorkbench() {
        assertThat(sql).contains("PAY_FAILED");
        assertThat(sql).contains("PENDING_REVIEW");
        assertThat(sql).contains("PENDING");
    }

    private static Path locateRepoRoot() {
        Path current = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6 && current != null; i++) {
            if (Files.exists(current.resolve("pom.xml")) && Files.exists(current.resolve("docs"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("无法定位仓库根目录");
    }
}
