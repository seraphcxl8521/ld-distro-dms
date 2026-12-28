package com.ld.dms.commission.infrastructure;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionReversalEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleOverrideEntity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class CommissionEntitiesMappingTest {

    private static final Pattern COLUMN_ROW = Pattern.compile("^\\| \\x60([a-z0-9_]+)\\x60 \\|.*");
    private static final List<String> FORBIDDEN_DOMAIN_IMPORT_PREFIXES = List.of(
            "org.springframework", "com.baomidou", "com.fasterxml.jackson", "org.apache.ibatis",
            "jakarta.persistence", "javax.persistence", "org.redisson");

    @Test
    void entitiesMapToExpectedTables() {
        assertThat(tableName(CommissionRuleEntity.class)).isEqualTo("cms_rule");
        assertThat(tableName(CommissionRuleOverrideEntity.class)).isEqualTo("cms_rule_item_override");
        assertThat(tableName(CommissionRecordEntity.class)).isEqualTo("cms_commission_record");
        assertThat(tableName(CommissionReversalEntity.class)).isEqualTo("cms_commission_reversal");
    }

    @Test
    void entityColumnsAlignWithGeneratedSchema() throws IOException {
        Path schema = repoRoot().resolve("docs/generated/db-schema.md");
        assertThat(schema).exists();

        assertColumnsAligned(CommissionRuleEntity.class, "cms_rule", schema);
        assertColumnsAligned(CommissionRuleOverrideEntity.class, "cms_rule_item_override", schema);
        assertColumnsAligned(CommissionRecordEntity.class, "cms_commission_record", schema);
        assertColumnsAligned(CommissionReversalEntity.class, "cms_commission_reversal", schema);
    }

    @Test
    void entitiesUseAssignedIdPrimaryKey() throws NoSuchFieldException {
        for (Class<?> entityClass : List.of(CommissionRuleEntity.class, CommissionRuleOverrideEntity.class,
                CommissionRecordEntity.class, CommissionReversalEntity.class)) {
            Field idField = findField(entityClass, "id");
            TableId tableId = idField.getAnnotation(TableId.class);
            assertThat(tableId).as(entityClass.getSimpleName() + " @TableId").isNotNull();
            assertThat(tableId.type()).isEqualTo(IdType.ASSIGN_ID);
        }
    }

    @Test
    void domainPackageHasNoFrameworkImports() throws IOException {
        Path domainDir = repoRoot().resolve("dms-commission/src/main/java/com/ld/dms/commission/domain");
        assertThat(domainDir).exists();
        List<String> violations = new ArrayList<>();
        int fileCount = 0;
        try (Stream<Path> files = Files.list(domainDir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                fileCount++;
                List<String> lines = Files.readAllLines(file);
                for (String line : lines) {
                    String trimmed = line.trim();
                    if (!trimmed.startsWith("import ")) {
                        continue;
                    }
                    for (String forbidden : FORBIDDEN_DOMAIN_IMPORT_PREFIXES) {
                        if (trimmed.startsWith("import " + forbidden)) {
                            violations.add(file.getFileName() + ": " + trimmed);
                        }
                    }
                }
            }
        }
        assertThat(fileCount).isGreaterThan(0);
        assertThat(violations).isEmpty();
    }

    private static void assertColumnsAligned(Class<?> entityClass, String tableName, Path schema) throws IOException {
        Set<String> expectedColumns = schemaColumns(schema, tableName);
        Set<String> entityColumns = new LinkedHashSet<>();
        for (Field field : allFields(entityClass)) {
            entityColumns.add(toSnakeCase(field.getName()));
        }
        assertThat(entityColumns)
                .as(entityClass.getSimpleName() + " columns vs db-schema.md " + tableName)
                .containsExactlyInAnyOrderElementsOf(expectedColumns);
    }

    private static Set<String> schemaColumns(Path schema, String tableName) throws IOException {
        List<String> lines = Files.readAllLines(schema);
        String heading = "### `" + tableName + "`";
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().equals(heading)) {
                start = i;
                break;
            }
        }
        assertThat(start).as("schema section " + tableName).isGreaterThanOrEqualTo(0);
        Set<String> columns = new LinkedHashSet<>();
        for (int i = start + 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith("### ")) {
                break;
            }
            Matcher matcher = COLUMN_ROW.matcher(line);
            if (matcher.matches()) {
                columns.add(matcher.group(1));
            }
        }
        assertThat(columns).as("schema columns for " + tableName).isNotEmpty();
        return columns;
    }

    private static List<Field> allFields(Class<?> entityClass) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = entityClass; current != null && current != Object.class;
             current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                    fields.add(field);
                }
            }
        }
        return fields;
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> current = type; current != null && current != Object.class;
             current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.getName().equals(name)) {
                    return field;
                }
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static String toSnakeCase(String name) {
        return name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    private static String tableName(Class<?> entityClass) {
        TableName annotation = entityClass.getAnnotation(TableName.class);
        assertThat(annotation).as(entityClass.getSimpleName() + " @TableName").isNotNull();
        return annotation.value();
    }

    private static Path repoRoot() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("docs/generated/db-schema.md"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("docs/generated/db-schema.md not found from " + Path.of("").toAbsolutePath());
    }
}
