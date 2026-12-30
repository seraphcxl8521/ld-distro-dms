package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateTenantBrandingRequest(
        @NotBlank(message = "租户名称不能为空") @Size(max = 128, message = "租户名称过长") String tenantName,
        String logoUrl,
        String themeColor) {
}
