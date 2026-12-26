package com.ld.dms.commission.api;

import com.ld.dms.commission.domain.CommissionStatus;

/**
 * 分润查询对外 Facade。
 */
public interface CommissionQueryFacade {

    CommissionStatus statusOf(long tenantId, long orderItemId, long beneficiaryDistributorId, String commissionType);
}
