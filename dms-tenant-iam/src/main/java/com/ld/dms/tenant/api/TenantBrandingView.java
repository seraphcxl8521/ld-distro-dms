package com.ld.dms.tenant.api;

/**
 * 租户品牌外观视图：租户名称、标志图与主题色。
 */
public record TenantBrandingView(long tenantId,
                                 String tenantName,
                                 String logoUrl,
                                 String themeColor) {
}
