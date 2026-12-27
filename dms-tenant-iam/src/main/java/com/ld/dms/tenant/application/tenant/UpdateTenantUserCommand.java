package com.ld.dms.tenant.application.tenant;

import java.util.List;

/**
 * 更新租户账号命令：mobile 为 null 表示保持原手机号不变，空白字符串表示清空手机号；
 * roleIds 为 null 或空列表表示清空角色绑定。
 */
public record UpdateTenantUserCommand(String mobile, List<Long> roleIds) {
}
