package com.ld.dms.distributor.api;

import com.ld.dms.distributor.domain.DistributorStatus;

import java.util.Optional;

/**
 * 分销商状态查询 Facade。
 */
public interface DistributorStatusFacade {

    boolean isActive(long tenantId, long distributorId);

    Optional<DistributorStatus> findStatus(long tenantId, long distributorId);
}
