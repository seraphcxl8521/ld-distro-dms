package com.ld.dms.distributor.application.tenant;

/**
 * 租户后台重置分销商密码命令。
 */
public record ResetDistributorPasswordCommand(String newPassword) {
}
