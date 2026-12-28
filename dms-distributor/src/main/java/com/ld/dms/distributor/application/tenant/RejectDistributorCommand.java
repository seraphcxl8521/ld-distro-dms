package com.ld.dms.distributor.application.tenant;

/**
 * 拒绝分销商入驻命令：reason 写入 extraJson 留痕并作为登录拒绝原因返回。
 */
public record RejectDistributorCommand(String reason) {
}
