package com.ld.dms.agent.store;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OAuthMapperSqlGuardTest {

    @Test
    void allCustomSqlIsParameterizedWithoutStringInterpolation() {
        List<String> statements = new ArrayList<>();
        collect(OAuthClientMapper.class, statements);
        collect(OAuthGrantMapper.class, statements);

        assertThat(statements).isNotEmpty();
        for (String sql : statements) {
            assertThat(sql).doesNotContain("${");
            assertThat(sql).contains("#{");
        }
    }

    @Test
    void clientLookupExplicitlyChecksTenantOwnershipOrGlobalClient() {
        Select select = method(OAuthClientMapper.class, "findByClientIdForTenant").getAnnotation(Select.class);
        String sql = String.join(" ", select.value());

        assertThat(sql).contains("tenant_id IS NULL OR tenant_id = #{tenantId}");
        assertThat(sql).contains("client_id = #{clientId}");
    }

    @Test
    void grantStatementsAlwaysCarryTenantScope() {
        for (Method method : OAuthGrantMapper.class.getDeclaredMethods()) {
            Select select = method.getAnnotation(Select.class);
            Update update = method.getAnnotation(Update.class);
            String sql = select != null ? String.join(" ", select.value())
                    : update != null ? String.join(" ", update.value()) : null;
            if (sql == null) {
                continue;
            }
            if (method.getName().equals("findByRefreshTokenHash")) {
                assertThat(sql).contains("refresh_token_hash = #{hash}");
                continue;
            }
            assertThat(sql).as(method.getName()).contains("tenant_id = #{tenantId}");
        }
    }

    private void collect(Class<?> mapper, List<String> statements) {
        for (Method method : mapper.getDeclaredMethods()) {
            Select select = method.getAnnotation(Select.class);
            Update update = method.getAnnotation(Update.class);
            if (select != null) {
                statements.add(String.join(" ", select.value()));
            }
            if (update != null) {
                statements.add(String.join(" ", update.value()));
            }
        }
    }

    private Method method(Class<?> mapper, String name) {
        for (Method method : mapper.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new AssertionError("Missing mapper method: " + name);
    }
}
