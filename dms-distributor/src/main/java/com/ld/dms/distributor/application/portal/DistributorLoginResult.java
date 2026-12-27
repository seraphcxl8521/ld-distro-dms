package com.ld.dms.distributor.application.portal;

import com.ld.dms.distributor.domain.DistributorStatus;

/**
 * 分销商登录结果：仅 ACTIVE 分销商签发 Token，status 恒为 ACTIVE。
 */
public record DistributorLoginResult(String token,
                                     long tenantId,
                                     long distributorId,
                                     String distributorNo,
                                     DistributorStatus status) {
}
