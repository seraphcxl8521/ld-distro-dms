package com.ld.dms.distributor.application.tenant;

/**
 * 租户后台人工创建分销商命令：parentId 为空时挂根节点，tierId 为空时自动分配最低等级。
 */
public record CreateDistributorCommand(String mobile,
                                       String password,
                                       String nickname,
                                       Long parentId,
                                       Long tierId) {
}
