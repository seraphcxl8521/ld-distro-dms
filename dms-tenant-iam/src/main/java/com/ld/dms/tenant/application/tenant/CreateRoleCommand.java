package com.ld.dms.tenant.application.tenant;

import java.util.List;

/**
 * 创建租户自定义角色命令。
 */
public record CreateRoleCommand(String roleCode, String roleName, List<String> permissionCodes) {
}
