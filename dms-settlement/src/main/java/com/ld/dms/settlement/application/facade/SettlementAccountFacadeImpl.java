package com.ld.dms.settlement.application.facade;

import com.ld.dms.common.money.Money;
import com.ld.dms.settlement.api.SettlementAccountFacade;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.application.account.SettlementAccountService;
import org.springframework.stereotype.Service;

/**
 * 结算账户对外 Facade：全部读取走纯只读快照，不触发任何写库。
 */
@Service
public class SettlementAccountFacadeImpl implements SettlementAccountFacade {

    private final SettlementAccountService settlementAccountService;

    public SettlementAccountFacadeImpl(SettlementAccountService settlementAccountService) {
        this.settlementAccountService = settlementAccountService;
    }

    @Override
    public Money withdrawableAmount(long tenantId, long distributorId) {
        return Money.ofCents(getAccountSnapshot(tenantId, distributorId).withdrawableAmount());
    }

    @Override
    public boolean hasArrears(long tenantId, long distributorId) {
        return getAccountSnapshot(tenantId, distributorId).arrearsAmount() > 0;
    }

    @Override
    public SettlementAccountSnapshot getAccountSnapshot(long tenantId, long distributorId) {
        return settlementAccountService.getAccountSnapshotReadOnly(tenantId, distributorId);
    }
}
