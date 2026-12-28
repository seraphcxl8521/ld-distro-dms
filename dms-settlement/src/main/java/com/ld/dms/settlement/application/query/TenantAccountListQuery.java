package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.SettlementAccountStatus;

/**
 * 租户端结算账户分页查询条件。
 */
public record TenantAccountListQuery(Long distributorId,
                                     SettlementAccountStatus status,
                                     Boolean hasArrears,
                                     int pageNo,
                                     int pageSize) {
}
