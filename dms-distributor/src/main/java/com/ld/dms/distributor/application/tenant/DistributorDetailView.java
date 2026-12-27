package com.ld.dms.distributor.application.tenant;

import com.ld.dms.distributor.domain.DistributorStatus;

import java.time.LocalDateTime;

/**
 * 分销商详情视图：只暴露脱敏手机号，绝不包含明文手机号或密文。
 */
public record DistributorDetailView(long id,
                                    String distributorNo,
                                    String inviteCode,
                                    String mobileMasked,
                                    String nickname,
                                    Long parentId,
                                    String ancestorPath,
                                    Integer depth,
                                    Long tierId,
                                    Integer tierLevel,
                                    DistributorStatus status,
                                    Long settledSalesAmount,
                                    Integer settledOrderCount,
                                    Integer directActiveCount,
                                    LocalDateTime createdAt,
                                    LocalDateTime updatedAt) {
}
