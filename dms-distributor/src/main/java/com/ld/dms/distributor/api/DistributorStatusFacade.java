package com.ld.dms.distributor.api;

/**
 * 分销商状态查询 Facade。
 */
public interface DistributorStatusFacade {

    boolean isActive(long tenantId, long distributorId);
}
