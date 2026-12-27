package com.ld.dms.distributor.application.tenant;

/**
 * 明文手机号查看结果：仅在通过权限校验并写入安全审计后返回。
 */
public record PlainMobileView(long distributorId, String mobile) {
}
