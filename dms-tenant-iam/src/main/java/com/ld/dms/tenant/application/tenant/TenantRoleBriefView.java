package com.ld.dms.tenant.application.tenant;

/**
 * 角色简要引用：内嵌于账号列表，供前端展示已绑定角色。
 */
public record TenantRoleBriefView(long id, String roleCode, String roleName) {
}
