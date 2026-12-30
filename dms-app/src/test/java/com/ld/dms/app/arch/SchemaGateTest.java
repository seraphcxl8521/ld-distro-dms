package com.ld.dms.app.arch;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Schema 门禁测试：解析全部 Flyway 迁移脚本，校验数据库硬约束与生成快照无漂移。
 */
class SchemaGateTest {

    private static final Path REPO_ROOT = locateRepoRoot();
    private static final Path MIGRATIONS_DIR = REPO_ROOT.resolve(
            "dms-app/src/main/resources/db/migration");
    private static final Path GENERATED = REPO_ROOT.resolve("docs/generated/db-schema.md");
    private static final Set<String> VALID_PREFIXES = Set.of("cmn_", "tnt_", "dst_", "ord_", "cms_", "stl_", "int_", "ai_", "agt_");
    private static final Pattern CHINESE = Pattern.compile("[\\u4e00-\\u9fa5]");

    private static String sql;
    private static List<SqlSchemaParser.TableDef> tables;

    @BeforeAll
    static void load() throws IOException {
        List<Path> migrations;
        try (var stream = Files.list(MIGRATIONS_DIR)) {
            migrations = stream.filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .collect(Collectors.toList());
        }
        assertThat(migrations).isNotEmpty();
        sql = migrations.stream().map(path -> {
            try {
                return Files.readString(path, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }).collect(Collectors.joining("\n"));
        tables = SqlSchemaParser.parse(sql);
    }

    @Test
    void parsesExactly31CoreTables() {
        assertThat(tables).hasSize(31);
        assertThat(tables.stream().map(SqlSchemaParser.TableDef::name))
                .contains("cmn_outbox_event", "cmn_event_consume_log", "cmn_audit_log", "shedlock", "tnt_tenant",
                        "dst_distributor", "ord_distribution_order", "cms_commission_record", "stl_account",
                        "int_callback_log", "ai_assistant_session", "ai_assistant_message", "agt_oauth_client",
                        "agt_oauth_grant");
    }

    @Test
    void allTablesUseAllowedModulePrefixes() {
        for (SqlSchemaParser.TableDef table : tables) {
            boolean valid = table.name().equals("shedlock")
                    || VALID_PREFIXES.stream().anyMatch(table.name()::startsWith);
            assertThat(valid).as("表 %s 必须使用合法模块前缀", table.name()).isTrue();
        }
    }

    @Test
    void allTablesUseInnoDbAndUtf8mb4() {
        for (SqlSchemaParser.TableDef table : tables) {
            assertThat(table.engine()).as(table.name()).isEqualToIgnoringCase("InnoDB");
            assertThat(table.charset()).as(table.name()).isEqualToIgnoringCase("utf8mb4");
            assertThat(table.collation()).as(table.name()).isEqualToIgnoringCase("utf8mb4_0900_ai_ci");
        }
    }

    @Test
    void noPhysicalForeignKeysAndNoAutoIncrement() {
        assertThat(Pattern.compile("\\bFOREIGN\\s+KEY\\b", Pattern.CASE_INSENSITIVE).matcher(sql).find())
                .as("严禁物理外键").isFalse();
        assertThat(Pattern.compile("\\bAUTO_INCREMENT\\b", Pattern.CASE_INSENSITIVE).matcher(sql).find())
                .as("严禁自增主键").isFalse();
        for (SqlSchemaParser.TableDef table : tables) {
            for (SqlSchemaParser.ColumnDef column : table.columns()) {
                assertThat(column.autoIncrement()).as("%s.%s 禁止自增", table.name(), column.name()).isFalse();
            }
        }
    }

    @Test
    void nonShedlockTablesHaveMandatoryTimestampsAndTimestampsAreNotNull() {
        for (SqlSchemaParser.TableDef table : tables) {
            if (table.name().equals("shedlock")) {
                continue;
            }
            assertThat(hasColumn(table, "created_at")).as("%s 缺少 created_at", table.name()).isTrue();
            assertThat(hasColumn(table, "updated_at")).as("%s 缺少 updated_at", table.name()).isTrue();
            SqlSchemaParser.ColumnDef createdAt = column(table, "created_at");
            SqlSchemaParser.ColumnDef updatedAt = column(table, "updated_at");
            assertThat(createdAt.notNull()).as("%s.created_at 必须非空", table.name()).isTrue();
            assertThat(updatedAt.notNull()).as("%s.updated_at 必须非空", table.name()).isTrue();
            assertThat(createdAt.args()).as("%s.created_at 精度", table.name()).startsWith("3");
            assertThat(updatedAt.args()).as("%s.updated_at 精度", table.name()).startsWith("3");
        }
    }

    @Test
    void allTablesAndColumnsHaveChineseComments() {
        for (SqlSchemaParser.TableDef table : tables) {
            assertThat(CHINESE.matcher(table.comment()).find())
                    .as("表 %s 缺少中文表注释", table.name()).isTrue();
            for (SqlSchemaParser.ColumnDef column : table.columns()) {
                assertThat(CHINESE.matcher(column.comment()).find())
                        .as("列 %s.%s 缺少中文列注释", table.name(), column.name()).isTrue();
            }
        }
    }

    @Test
    void softDeleteTablesHaveUnifiedColumnsAndDeleteTokenInUniqueIndexes() {
        for (SqlSchemaParser.TableDef table : tables) {
            boolean hasDeletedAt = hasColumn(table, "deleted_at");
            boolean hasDeleteToken = hasColumn(table, "delete_token");
            assertThat(hasDeletedAt).as("%s deleted_at 与 delete_token 必须成对出现", table.name())
                    .isEqualTo(hasDeleteToken);
            if (!hasDeletedAt) {
                continue;
            }
            assertThat(column(table, "deleted_at").notNull()).as("%s.deleted_at 必须可空", table.name()).isFalse();
            assertThat(column(table, "delete_token").notNull()).as("%s.delete_token 必须非空", table.name()).isTrue();
            for (SqlSchemaParser.IndexDef index : table.indexes()) {
                if (index.definition().toUpperCase().startsWith("UNIQUE")) {
                    assertThat(index.definition()).as("%s 唯一索引 %s 必须包含 delete_token", table.name(), index.name())
                            .contains("delete_token");
                }
            }
        }
    }

    @Test
    void generatedSchemaSnapshotIsInSyncWithMigration() throws IOException {
        assertThat(Files.exists(GENERATED)).as("docs/generated/db-schema.md 必须由脚本生成").isTrue();
        String markdown = Files.readString(GENERATED, StandardCharsets.UTF_8);
        for (SqlSchemaParser.TableDef table : tables) {
            assertThat(markdown).as("快照缺少表 %s", table.name())
                    .contains("### `" + table.name() + "`");
            assertThat(markdown).contains(table.comment());
            for (SqlSchemaParser.ColumnDef column : table.columns()) {
                assertThat(markdown).as("快照缺少列 %s.%s", table.name(), column.name())
                        .contains("| `" + column.name() + "` |");
            }
        }
        String digest = sha256Hex(sql);
        assertThat(markdown).as("快照中迁移脚本 SHA-256 与当前迁移不一致，请运行 make generate-db-schema")
                .contains(digest);
    }

    @Test
    void moneyColumnsUseBigintCentsInsteadOfFloatingTypes() {
        assertThat(Pattern.compile("\\b(FLOAT|DOUBLE)\\b", Pattern.CASE_INSENSITIVE).matcher(sql).find())
                .as("严禁使用 FLOAT/DOUBLE 存储金额").isFalse();
        for (SqlSchemaParser.TableDef table : tables) {
            for (SqlSchemaParser.ColumnDef column : table.columns()) {
                if (column.name().endsWith("_amount") || column.name().equals("amount")
                        || column.name().equals("balance_before") || column.name().equals("balance_after")) {
                    assertThat(column.type()).as("%s.%s 必须使用 BIGINT（分）", table.name(), column.name())
                            .isEqualTo("BIGINT");
                }
            }
        }
    }

    @Test
    void nonShedlockTablesReserveExtraJsonAndPiiColumnsUseEncryptedMaskedOrHashSuffix() {
        for (SqlSchemaParser.TableDef table : tables) {
            if (!table.name().equals("shedlock")) {
                assertThat(hasColumn(table, "extra_json")).as("%s 必须预留 extra_json", table.name()).isTrue();
                assertThat(column(table, "extra_json").notNull()).as("%s.extra_json 必须可空", table.name()).isFalse();
            }
            for (SqlSchemaParser.ColumnDef column : table.columns()) {
                if (column.name().contains("mobile") || column.name().contains("contact_phone")
                        || column.name().contains("payee_info") || column.name().contains("secret")) {
                    assertThat(column.name()).as("PII/密钥列必须使用 encrypted/masked/hash 后缀：%s.%s",
                            table.name(), column.name())
                            .matches(".*(encrypted|masked|hash)$");
                }
            }
        }
    }

    private static boolean hasColumn(SqlSchemaParser.TableDef table, String columnName) {
        return table.columns().stream().anyMatch(c -> c.name().equals(columnName));
    }

    private static SqlSchemaParser.ColumnDef column(SqlSchemaParser.TableDef table, String columnName) {
        return table.columns().stream().filter(c -> c.name().equals(columnName)).findFirst().orElseThrow();
    }

    private static String sha256Hex(String source) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(source.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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
