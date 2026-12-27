package com.ld.dms.tenant.domain;

import com.ld.dms.tenant.api.TenantPermission;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class BuiltInRoleCodeTest {

    @Test
    void tenantAdminHasAllPermissions() {
        assertThat(BuiltInRoleCode.TENANT_ADMIN.defaultPermissions())
                .containsExactlyInAnyOrder(TenantPermission.values());
        assertThat(BuiltInRoleCode.TENANT_ADMIN.defaultPermissionCodes())
                .containsExactlyInAnyOrderElementsOf(TenantPermission.allCodes());
    }

    @Test
    void operatorAndFinanceOnlyUseKnownPermissionsAndDifferByDuty() {
        for (BuiltInRoleCode role : BuiltInRoleCode.values()) {
            assertThat(role.roleName()).isNotBlank();
            assertThat(role.defaultPermissions()).isNotEmpty();
            assertThat(role.defaultPermissions())
                    .allMatch(p -> TenantPermission.isValidCode(p.code()));
            assertThat(role.defaultPermissionCodes())
                    .hasSize(role.defaultPermissions().size());
        }
        assertThat(BuiltInRoleCode.OPERATOR.defaultPermissions())
                .contains(TenantPermission.DISTRIBUTOR_AUDIT, TenantPermission.DISTRIBUTOR_REPARENT,
                        TenantPermission.COMMISSION_RULE_WRITE, TenantPermission.DISTRIBUTOR_READ)
                .doesNotContain(TenantPermission.WITHDRAWAL_APPROVE, TenantPermission.PAYOUT_RETRY,
                        TenantPermission.PII_DECRYPT, TenantPermission.EXPORT_EXECUTE,
                        TenantPermission.IAM_USER_WRITE, TenantPermission.IAM_ROLE_WRITE,
                        TenantPermission.TENANT_SETTING_WRITE);
        assertThat(BuiltInRoleCode.FINANCE.defaultPermissions())
                .contains(TenantPermission.WITHDRAWAL_APPROVE, TenantPermission.PAYOUT_RETRY,
                        TenantPermission.SETTLEMENT_READ, TenantPermission.PII_DECRYPT,
                        TenantPermission.EXPORT_EXECUTE, TenantPermission.ORDER_READ)
                .doesNotContain(TenantPermission.DISTRIBUTOR_AUDIT, TenantPermission.DISTRIBUTOR_REPARENT,
                        TenantPermission.DISTRIBUTOR_STATUS_WRITE, TenantPermission.COMMISSION_RULE_WRITE,
                        TenantPermission.IAM_USER_WRITE, TenantPermission.IAM_ROLE_WRITE,
                        TenantPermission.TENANT_SETTING_WRITE);
    }

    @Test
    void defaultPermissionSetsAreImmutable() {
        Set<TenantPermission> perms = BuiltInRoleCode.OPERATOR.defaultPermissions();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> perms.add(TenantPermission.PII_DECRYPT))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void builtInCodeLookupOnlyMatchesEnumNames() {
        Set<String> names = Arrays.stream(BuiltInRoleCode.values()).map(Enum::name).collect(Collectors.toSet());
        assertThat(names).containsExactlyInAnyOrder("TENANT_ADMIN", "OPERATOR", "FINANCE");
        for (String name : names) {
            assertThat(BuiltInRoleCode.isBuiltInCode(name)).isTrue();
        }
        assertThat(BuiltInRoleCode.isBuiltInCode("CUSTOM_ROLE")).isFalse();
        assertThat(BuiltInRoleCode.isBuiltInCode(null)).isFalse();
        assertThat(BuiltInRoleCode.isBuiltInCode("tenant_admin")).isFalse();
    }
}
