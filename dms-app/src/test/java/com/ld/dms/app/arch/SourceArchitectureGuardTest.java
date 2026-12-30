package com.ld.dms.app.arch;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 源码静态架构守卫：
 * 1）业务模块禁止引用其他业务模块的 infrastructure / Mapper；
 * 2）MyBatis XML/注解禁止出现 ${...} 非参数化 SQL 插值；
 * 3）业务模块禁止绕过约定持久层拼接原生 SQL。
 */
class SourceArchitectureGuardTest {

    private static final Path REPO_ROOT = locateRepoRoot();
    private static final List<String> BUSINESS_MODULES = List.of(
            "dms-tenant-iam", "dms-distributor", "dms-order",
            "dms-commission", "dms-settlement", "dms-integration");
    private static final List<String> AI_MODULES = List.of("dms-assistant", "dms-agent");
    private static final Pattern SQL_INTERPOLATION = Pattern.compile("\\$\\{[^}]*}");
    private static final Pattern RAW_SQL_CONCAT = Pattern.compile(
            "(?i)(createNativeQuery|createQuery\\s*\\(\\s*\"[^\"]*\"\\s*\\+|jdbcTemplate\\.(query|update|execute)\\s*\\(\\s*\"[^\"]*\"\\s*\\+|Statement\\s*\\(\\s*\"[^\"]*\"\\s*\\+|executeQuery\\s*\\(\\s*\"[^\"]*\"\\s*\\+)");
    private static final Pattern MAPPER_ANNOTATION = Pattern.compile(
            "@(Select|Insert|Update|Delete)\\s*\\(", Pattern.MULTILINE);

    private static List<Path> javaFiles;
    private static List<Path> xmlFiles;

    @BeforeAll
    static void collectFiles() throws IOException {
        javaFiles = new ArrayList<>();
        xmlFiles = new ArrayList<>();
        List<String> scannedModules = new ArrayList<>(BUSINESS_MODULES);
        scannedModules.addAll(AI_MODULES);
        for (String module : scannedModules) {
            Path src = REPO_ROOT.resolve(module).resolve("src");
            if (!Files.isDirectory(src)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(src)) {
                stream.filter(Files::isRegularFile).forEach(path -> {
                    if (path.toString().endsWith(".java")) {
                        javaFiles.add(path);
                    } else if (path.toString().endsWith(".xml")) {
                        xmlFiles.add(path);
                    }
                });
            }
        }
        Path appSrc = REPO_ROOT.resolve("dms-app/src");
        if (Files.isDirectory(appSrc)) {
            try (Stream<Path> stream = Files.walk(appSrc)) {
                stream.filter(Files::isRegularFile).forEach(path -> {
                    if (path.toString().endsWith(".java") && !path.toString().contains("/src/test/")) {
                        javaFiles.add(path);
                    } else if (path.toString().endsWith(".xml")) {
                        xmlFiles.add(path);
                    }
                });
            }
        }
    }

    @Test
    void businessModulesDoNotReferenceOtherModulesInfrastructureOrMappers() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String module : BUSINESS_MODULES) {
            Path src = REPO_ROOT.resolve(module).resolve("src/main/java");
            if (!Files.isDirectory(src)) {
                continue;
            }
            for (String other : BUSINESS_MODULES) {
                if (other.equals(module)) {
                    continue;
                }
                String otherPkg = packageOf(other);
                Pattern forbidden = Pattern.compile(
                        "import\\s+(?:static\\s+)?" + Pattern.quote(otherPkg) + "\\.(?:infrastructure|.*Mapper)\\b");
                try (Stream<Path> stream = Files.walk(src)) {
                    List<Path> moduleFiles = stream
                            .filter(p -> p.toString().endsWith(".java"))
                            .toList();
                    for (Path file : moduleFiles) {
                        String content = Files.readString(file, StandardCharsets.UTF_8);
                        Matcher matcher = forbidden.matcher(content);
                        if (matcher.find()) {
                            violations.add(REPO_ROOT.relativize(file) + " -> " + matcher.group());
                        }
                    }
                }
            }
        }
        assertThat(violations).as("业务模块禁止跨模块引用其他模块 infrastructure 或 Mapper").isEmpty();
    }

    @Test
    void mybatisXmlAndAnnotationsDoNotContainNonParameterizedInterpolation() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : xmlFiles) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            if (SQL_INTERPOLATION.matcher(content).find()) {
                violations.add(REPO_ROOT.relativize(file) + " 包含 ${...} 插值");
            }
        }
        for (Path file : javaFiles) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            Matcher annotations = MAPPER_ANNOTATION.matcher(content);
            while (annotations.find()) {
                int start = annotations.start();
                String snippet = content.substring(start, Math.min(content.length(), start + 2000));
                if (SQL_INTERPOLATION.matcher(snippet).find()) {
                    violations.add(REPO_ROOT.relativize(file) + " MyBatis 注解包含 ${...} 插值");
                }
            }
        }
        assertThat(violations).as("MyBatis XML/注解禁止 ${...} 非参数化 SQL 插值").isEmpty();
    }

    @Test
    void businessModulesDoNotBypassConventionPersistenceWithRawSqlConcatenation() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFiles) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            String normalized = content.replaceAll("\\s+", " ");
            if (RAW_SQL_CONCAT.matcher(normalized).find()) {
                violations.add(REPO_ROOT.relativize(file).toString());
            }
        }
        assertThat(violations).as("禁止绕过约定持久层拼接原生 SQL").isEmpty();
    }

    @Test
    void businessModulesDoNotIssueUnscopedScheduledTasksWithoutTenantContext() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFiles) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            if (content.contains("@Scheduled") && !file.toString().contains("/dms-app/")) {
                violations.add(REPO_ROOT.relativize(file).toString());
            }
        }
        assertThat(violations).as("定时任务必须集中声明在 dms-app 并恢复/清理 TenantContext").isEmpty();
    }

    @Test
    void commonAndBusinessModulesDoNotReferenceAiKitOrAdapterModules() throws IOException {
        Pattern forbidden = Pattern.compile(
                "import\\s+(?:static\\s+)?(?:com\\.cxl\\.ai|com\\.ld\\.dms\\.assistant|com\\.ld\\.dms\\.agent)\\b");
        List<String> modules = new ArrayList<>(List.of("dms-common"));
        modules.addAll(BUSINESS_MODULES);
        List<String> violations = new ArrayList<>();
        for (String module : modules) {
            for (Path file : mainJavaFiles(module)) {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                if (forbidden.matcher(content).find()) {
                    violations.add(REPO_ROOT.relativize(file).toString());
                }
            }
        }
        assertThat(violations).as("dms-common 与业务模块禁止引用 AI Kit 或 assistant/agent 适配模块").isEmpty();
    }

    @Test
    void assistantModuleDoesNotReferenceBusinessDomainsOrAgent() throws IOException {
        Pattern forbidden = Pattern.compile(
                "import\\s+(?:static\\s+)?com\\.ld\\.dms\\.(?:distributor|order|commission|settlement|integration|agent)\\b");
        List<String> violations = new ArrayList<>();
        for (Path file : mainJavaFiles("dms-assistant")) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            if (forbidden.matcher(content).find()) {
                violations.add(REPO_ROOT.relativize(file).toString());
            }
        }
        assertThat(violations).as("dms-assistant 禁止引用业务域与 dms-agent").isEmpty();
    }

    @Test
    void agentModuleDoesNotReferenceBusinessInfrastructureOrMappers() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : mainJavaFiles("dms-agent")) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            for (String other : BUSINESS_MODULES) {
                Pattern forbidden = Pattern.compile(
                        "import\\s+(?:static\\s+)?" + Pattern.quote(packageOf(other)) + "\\.(?:infrastructure|.*Mapper)\\b");
                if (forbidden.matcher(content).find()) {
                    violations.add(REPO_ROOT.relativize(file) + " -> " + other);
                }
            }
        }
        assertThat(violations).as("dms-agent 禁止引用业务模块 infrastructure 或 Mapper").isEmpty();
    }

    private static List<Path> mainJavaFiles(String module) throws IOException {
        Path src = REPO_ROOT.resolve(module).resolve("src/main/java");
        if (!Files.isDirectory(src)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(src)) {
            return stream.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }

    private static String packageOf(String module) {
        return switch (module) {
            case "dms-tenant-iam" -> "com.ld.dms.tenant";
            case "dms-distributor" -> "com.ld.dms.distributor";
            case "dms-order" -> "com.ld.dms.order";
            case "dms-commission" -> "com.ld.dms.commission";
            case "dms-settlement" -> "com.ld.dms.settlement";
            case "dms-integration" -> "com.ld.dms.integration";
            default -> throw new IllegalArgumentException(module);
        };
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
