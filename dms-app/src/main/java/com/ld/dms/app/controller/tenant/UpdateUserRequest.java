package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.Pattern;

import java.util.List;

public record UpdateUserRequest(@Pattern(regexp = "^(?:$|1[3-9]\\d{9})$", message = "手机号格式不正确") String mobile,
                                List<Long> roleIds) {
}
