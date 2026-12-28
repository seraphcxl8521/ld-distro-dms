package com.ld.dms.distributor.application.portal;

import com.ld.dms.distributor.domain.DistributorStatus;

import java.time.LocalDateTime;

/**
 * 直属下级分销商视图：手机号仅返回脱敏值。
 */
public record DirectSubordinateView(long distributorId,
                                    String distributorNo,
                                    String nickname,
                                    String mobileMasked,
                                    DistributorStatus status,
                                    Long tierId,
                                    int tierLevel,
                                    LocalDateTime createdAt) {
}
