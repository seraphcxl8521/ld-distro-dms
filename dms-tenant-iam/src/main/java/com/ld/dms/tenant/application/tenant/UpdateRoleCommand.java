package com.ld.dms.tenant.application.tenant;

import java.util.List;

/**
 * 更新租户角色命令：角色编码不可修改；permissionCodes 为 null 或空列表表示清空权限。
 */
public record UpdateRoleCommand(String roleName, List<String> permissionCodes) {
}
