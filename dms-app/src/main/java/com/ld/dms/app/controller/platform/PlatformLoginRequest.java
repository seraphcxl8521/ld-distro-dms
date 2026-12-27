package com.ld.dms.app.controller.platform;

import jakarta.validation.constraints.NotBlank;

/**
 * 平台端登录请求。
 */
public record PlatformLoginRequest(@NotBlank(message = "用户名不能为空") String username,
                                   @NotBlank(message = "密码不能为空") String password) {
}
