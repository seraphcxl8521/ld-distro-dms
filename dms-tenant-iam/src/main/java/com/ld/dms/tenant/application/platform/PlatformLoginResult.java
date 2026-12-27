package com.ld.dms.tenant.application.platform;

/**
 * 平台端登录结果：Sa-Token Token 与账号基本信息。
 */
public record PlatformLoginResult(String token, long userId, String username) {
}
