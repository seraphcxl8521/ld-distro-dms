package com.ld.dms.app.security;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DevLoggingConfigGuardTest {

    private static final Set<String> SAFE_LEVELS = Set.of("INFO", "WARN", "ERROR", "FATAL", "OFF");
    private static final List<String> SENSITIVE_MAPPERS = List.of(
            "com.ld.dms.integration.infrastructure.mapper.ChannelConfigMapper",
            "com.ld.dms.tenant.infrastructure.mapper.UserMapper",
            "com.ld.dms.distributor.infrastructure.mapper.DistributorMapper");

    @Test
    void devKeepsDebugButSuppressesSensitiveMapperSqlParams() {
        Map<String, String> levels = loggingLevels("application-dev.yml");

        assertThat(levels.get("com.ld.dms")).isEqualTo("DEBUG");
        for (String mapper : SENSITIVE_MAPPERS) {
            assertThat(levels)
                    .as("dev logging.level.%s must be explicitly configured", mapper)
                    .containsKey(mapper);
            assertThat(SAFE_LEVELS)
                    .as("dev logging.level.%s must not log SQL parameters", mapper)
                    .contains(levels.get(mapper));
        }
    }

    @Test
    void baseAndProdNeverEnableDebugForApplicationOrSensitiveMappers() {
        for (String file : List.of("application.yml", "application-prod.yml")) {
            Map<String, String> levels = loggingLevels(file);
            assertNotDebugOrTrace(file, levels, "com.ld.dms");
            for (String mapper : SENSITIVE_MAPPERS) {
                assertNotDebugOrTrace(file, levels, mapper);
            }
        }
    }

    private static void assertNotDebugOrTrace(String file, Map<String, String> levels, String logger) {
        String level = levels.get(logger);
        if (level != null) {
            assertThat(level.toUpperCase())
                    .as("%s logging.level.%s", file, logger)
                    .isNotIn("DEBUG", "TRACE", "ALL");
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> loggingLevels(String resource) {
        try (InputStream in = DevLoggingConfigGuardTest.class.getResourceAsStream("/" + resource)) {
            assertThat(in).as("classpath resource %s", resource).isNotNull();
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> logging = root == null ? null : (Map<String, Object>) root.get("logging");
            Map<String, Object> level = logging == null ? null : (Map<String, Object>) logging.get("level");
            if (level == null) {
                return Map.of();
            }
            return level.entrySet().stream()
                    .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> String.valueOf(e.getValue())));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read " + resource, e);
        }
    }
}
