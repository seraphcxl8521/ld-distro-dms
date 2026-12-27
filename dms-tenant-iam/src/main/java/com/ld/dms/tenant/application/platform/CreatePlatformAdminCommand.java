package com.ld.dms.tenant.application.platform;

/**
 * 新建平台管理员命令：mobile 可选。
 */
public record CreatePlatformAdminCommand(String username, String password, String mobile) {
}
