package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CreateDistributorRequest(@NotBlank(message = "手机号不能为空")
                                       @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确") String mobile,
                                       @NotBlank(message = "密码不能为空") String password,
                                       String nickname,
                                       @Min(value = 0, message = "上级分销商 ID 非法") Long parentId,
                                       @Min(value = 1, message = "等级 ID 非法") Long tierId) {
}
