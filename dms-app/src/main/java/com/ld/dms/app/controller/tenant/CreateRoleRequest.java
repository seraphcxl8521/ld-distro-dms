package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record CreateRoleRequest(@NotBlank(message = "角色编码不能为空") String roleCode,
                                @NotBlank(message = "角色名称不能为空") String roleName,
                                List<String> permissionCodes) {
}
