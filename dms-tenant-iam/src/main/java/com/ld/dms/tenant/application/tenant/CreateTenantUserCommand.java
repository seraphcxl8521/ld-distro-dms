package com.ld.dms.tenant.application.tenant;

import java.util.List;

/**
 * 创建租户账号命令：新账号默认启用态；mobile 为可选的明文手机号，由服务端加密与脱敏后落库。
 */
public record CreateTenantUserCommand(String username, String password, String mobile, List<Long> roleIds) {
}
