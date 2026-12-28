package com.ld.dms.distributor.application.portal;

import com.ld.dms.distributor.domain.DistributorStatus;

/**
 * 分销商个人资料视图：手机号仅返回脱敏值，不返回密文与密码哈希。
 */
public record DistributorProfileView(long distributorId,
                                     String distributorNo,
                                     String inviteCode,
                                     String mobileMasked,
                                     String nickname,
                                     DistributorStatus status,
                                     Long tierId,
                                     int tierLevel,
                                     long settledSalesAmount,
                                     int settledOrderCount,
                                     int directActiveCount) {
}
