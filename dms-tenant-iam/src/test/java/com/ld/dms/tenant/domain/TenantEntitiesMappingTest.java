package com.ld.dms.tenant.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import org.apache.ibatis.annotations.Mapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 实体列映射与 V1__init_schema.sql 3.2 节 tnt_* 表逐列对齐守卫。
 */
class TenantEntitiesMappingTest {

    private static final List<String> BASE_FIELDS = List.of("id", "createdAt", "updatedAt", "extraJson");

    @Test
    void entityTablesMatchExpectedNames() {
        assertThat(TenantEntity.class.getAnnotation(TableName.class).value()).isEqualTo("tnt_tenant");
        assertThat(TenantSettingEntity.class.getAnnotation(TableName.class).value()).isEqualTo("tnt_tenant_setting");
        assertThat(UserEntity.class.getAnnotation(TableName.class).value()).isEqualTo("tnt_user");
        assertThat(RoleEntity.class.getAnnotation(TableName.class).value()).isEqualTo("tnt_role");
        assertThat(UserRoleEntity.class.getAnnotation(TableName.class).value()).isEqualTo("tnt_user_role");
    }

    @Test
    void declaredColumnsMatchMigrationDdl() {
        assertColumns(TenantEntity.class, Set.of(
                "tenant_code", "tenant_name", "logo_url", "theme_color", "status", "contact_name",
                "contact_phone_encrypted", "contact_phone_masked",
                "deleted_at", "delete_token"));
        assertColumns(TenantSettingEntity.class, Set.of(
                "tenant_id", "auto_approve_distributor", "self_purchase_commission",
                "settlement_window_days", "max_commission_depth",
                "withdraw_min_amount", "withdraw_fee_rate_bps", "withdraw_auto_approve_limit",
                "deleted_at", "delete_token"));
        assertColumns(UserEntity.class, Set.of(
                "tenant_id", "account_type", "username", "password_hash",
                "mobile_encrypted", "mobile_hash", "mobile_masked", "status", "token_version",
                "deleted_at", "delete_token"));
        assertColumns(RoleEntity.class, Set.of(
                "tenant_id", "role_code", "role_name", "permission_codes_json",
                "deleted_at", "delete_token"));
        assertColumns(UserRoleEntity.class, Set.of("tenant_id", "user_id", "role_id"));
    }

    @Test
    void allEntityFieldsHaveGetterAndSetter() throws NoSuchMethodException {
        for (Class<?> type : List.of(TenantEntity.class, TenantSettingEntity.class,
                UserEntity.class, RoleEntity.class, UserRoleEntity.class)) {
            for (Field field : declaredFields(type)) {
                String suffix = Character.toUpperCase(field.getName().charAt(0)) + field.getName().substring(1);
                Method getter = type.getMethod("get" + suffix);
                Method setter = type.getMethod("set" + suffix, field.getType());
                assertThat(getter.getReturnType()).isEqualTo(field.getType());
                assertThat(setter.getParameterTypes()).containsExactly(field.getType());
            }
        }
    }

    @Test
    void mappersAreRegisteredAndExtendBaseMapper() {
        for (Class<?> mapper : List.of(TenantMapper.class, TenantSettingMapper.class,
                UserMapper.class, RoleMapper.class, UserRoleMapper.class)) {
            assertThat(mapper.isAnnotationPresent(Mapper.class)).as(mapper.getSimpleName()).isTrue();
            assertThat(com.baomidou.mybatisplus.core.mapper.BaseMapper.class).isAssignableFrom(mapper);
        }
    }

    private static List<Field> declaredFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                fields.add(field);
            }
        }
        return fields;
    }

    private static void assertColumns(Class<?> type, Set<String> expectedColumns) {
        assertThat(BaseEntity.class).isAssignableFrom(type);
        Set<String> actualColumns = declaredFields(type).stream()
                .map(f -> toSnakeCase(f.getName()))
                .collect(Collectors.toSet());
        assertThat(actualColumns)
                .as(type.getSimpleName() + " columns")
                .containsExactlyInAnyOrderElementsOf(expectedColumns);
        Set<String> actualFields = declaredFields(type).stream().map(Field::getName).collect(Collectors.toSet());
        assertThat(actualFields).doesNotContainAnyElementsOf(BASE_FIELDS);
    }

    private static String toSnakeCase(String camel) {
        StringBuilder sb = new StringBuilder();
        for (char c : camel.toCharArray()) {
            if (Character.isUpperCase(c)) {
                sb.append('_').append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
