package com.ld.dms.distributor.application.tenant;

import com.ld.dms.distributor.domain.DistributorStatus;

import java.time.LocalDateTime;

/**
 * 分销商列表视图：只暴露脱敏手机号，绝不包含明文手机号或密文。
 */
public record DistributorSummaryView(long id,
                                     String distributorNo,
                                     String inviteCode,
                                     String mobileMasked,
                                     String nickname,
                                     Long parentId,
                                     Integer depth,
                                     Long tierId,
                                     Integer tierLevel,
                                     DistributorStatus status,
                                     Integer directActiveCount,
                                     LocalDateTime createdAt) {
}
