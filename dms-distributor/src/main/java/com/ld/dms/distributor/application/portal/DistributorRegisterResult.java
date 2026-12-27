package com.ld.dms.distributor.application.portal;

import com.ld.dms.distributor.domain.DistributorStatus;

/**
 * 分销商注册入驻结果：返回系统生成的编号与邀请码及当前状态（自动通过为 ACTIVE，人工审核为 PENDING）。
 */
public record DistributorRegisterResult(long distributorId,
                                        String distributorNo,
                                        String inviteCode,
                                        DistributorStatus status) {
}
