package com.ld.dms.settlement.api;

import com.ld.dms.common.money.Money;

/**
 * 结算账户对外 Facade。
 */
public interface SettlementAccountFacade {

    Money withdrawableAmount(long tenantId, long distributorId);

    boolean hasArrears(long tenantId, long distributorId);

    SettlementAccountSnapshot getAccountSnapshot(long tenantId, long distributorId);
}
