package com.ld.dms.tenant.application.tenant;

/**
 * 更新租户品牌外观命令：租户名称、标志图与主题色。
 */
public record UpdateTenantBrandingCommand(String tenantName, String logoUrl, String themeColor) {
}
