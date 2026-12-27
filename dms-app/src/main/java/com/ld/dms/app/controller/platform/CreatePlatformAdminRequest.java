package com.ld.dms.app.controller.platform;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 新建平台管理员请求：mobile 可选。
 */
public record CreatePlatformAdminRequest(
        @NotBlank(message = "用户名不能为空") String username,
        @NotBlank(message = "密码不能为空") String password,
        @Pattern(regexp = "^$|^1\\d{10}$", message = "手机号格式不正确") String mobile) {
}
