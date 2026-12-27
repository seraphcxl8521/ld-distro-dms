package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.util.List;

public record CreateUserRequest(@NotBlank(message = "用户名不能为空") String username,
                                @NotBlank(message = "密码不能为空") String password,
                                @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确") String mobile,
                                List<Long> roleIds) {
}
