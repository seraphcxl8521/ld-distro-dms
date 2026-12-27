package com.ld.dms.tenant.domain;

import com.ld.dms.tenant.api.TenantPermission;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

import static com.ld.dms.tenant.api.TenantPermission.COMMISSION_RECORD_READ;
import static com.ld.dms.tenant.api.TenantPermission.COMMISSION_RULE_READ;
import static com.ld.dms.tenant.api.TenantPermission.COMMISSION_RULE_WRITE;
import static com.ld.dms.tenant.api.TenantPermission.DISTRIBUTOR_AUDIT;
import static com.ld.dms.tenant.api.TenantPermission.DISTRIBUTOR_READ;
import static com.ld.dms.tenant.api.TenantPermission.DISTRIBUTOR_REPARENT;
import static com.ld.dms.tenant.api.TenantPermission.DISTRIBUTOR_STATUS_WRITE;
import static com.ld.dms.tenant.api.TenantPermission.DISTRIBUTOR_TIER_WRITE;
import static com.ld.dms.tenant.api.TenantPermission.EXPORT_EXECUTE;
import static com.ld.dms.tenant.api.TenantPermission.IAM_ROLE_READ;
import static com.ld.dms.tenant.api.TenantPermission.IAM_ROLE_WRITE;
import static com.ld.dms.tenant.api.TenantPermission.IAM_USER_READ;
import static com.ld.dms.tenant.api.TenantPermission.IAM_USER_WRITE;
import static com.ld.dms.tenant.api.TenantPermission.ORDER_READ;
import static com.ld.dms.tenant.api.TenantPermission.PAYOUT_RETRY;
import static com.ld.dms.tenant.api.TenantPermission.PII_DECRYPT;
import static com.ld.dms.tenant.api.TenantPermission.SETTLEMENT_READ;
import static com.ld.dms.tenant.api.TenantPermission.TENANT_SETTING_READ;
import static com.ld.dms.tenant.api.TenantPermission.TENANT_SETTING_WRITE;
import static com.ld.dms.tenant.api.TenantPermission.WITHDRAWAL_APPROVE;

/**
 * 租户预置内置角色编码及默认权限集合：不可删除、不可降权。
 */
public enum BuiltInRoleCode {

    TENANT_ADMIN("租户管理员", EnumSet.allOf(TenantPermission.class)),

    OPERATOR("运营", EnumSet.of(
            TENANT_SETTING_READ,
            IAM_USER_READ, IAM_ROLE_READ,
            DISTRIBUTOR_READ, DISTRIBUTOR_AUDIT, DISTRIBUTOR_REPARENT, DISTRIBUTOR_TIER_WRITE, DISTRIBUTOR_STATUS_WRITE,
            COMMISSION_RULE_READ, COMMISSION_RULE_WRITE, COMMISSION_RECORD_READ,
            ORDER_READ,
            SETTLEMENT_READ)),

    FINANCE("财务", EnumSet.of(
            TENANT_SETTING_READ,
            COMMISSION_RULE_READ, COMMISSION_RECORD_READ,
            ORDER_READ,
            SETTLEMENT_READ, WITHDRAWAL_APPROVE, PAYOUT_RETRY,
            PII_DECRYPT, EXPORT_EXECUTE));

    private final String roleName;
    private final Set<TenantPermission> defaultPermissions;

    BuiltInRoleCode(String roleName, Set<TenantPermission> defaultPermissions) {
        this.roleName = roleName;
        this.defaultPermissions = Set.copyOf(defaultPermissions);
    }

    public String roleName() {
        return roleName;
    }

    public Set<TenantPermission> defaultPermissions() {
        return defaultPermissions;
    }

    public Set<String> defaultPermissionCodes() {
        return defaultPermissions.stream()
                .map(TenantPermission::code)
                .collect(Collectors.toUnmodifiableSet());
    }

    public static boolean isBuiltInCode(String roleCode) {
        return Arrays.stream(values()).anyMatch(role -> role.name().equals(roleCode));
    }
}
