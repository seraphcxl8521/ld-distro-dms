package com.ld.dms.tenant.application.tenant;

/**
 * 只读权限目录项：来源于 TenantPermission 枚举。
 */
public record PermissionItemView(String code, String displayName, String group) {
}
