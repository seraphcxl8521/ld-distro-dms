package com.ld.dms.distributor.application.tree;

import com.ld.dms.distributor.domain.DistributorStatus;

/**
 * 下级树节点视图：仅返回脱敏手机号。
 */
public record SubtreeNodeView(long id,
                              String distributorNo,
                              String nickname,
                              String mobileMasked,
                              long parentId,
                              int depth,
                              Long tierId,
                              int tierLevel,
                              DistributorStatus status,
                              int directActiveCount) {
}
