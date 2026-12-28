package com.ld.dms.app.config;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.distributor.api.DistributorTerminationGuard;
import com.ld.dms.settlement.api.SettlementAccountFacade;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DistributorWiringConfig {

    static final String UNSETTLED_MESSAGE = "分销商存在未结余额或待抵扣欠款，请先结清或确认人工核销";
    static final String SETTLEMENT_UNAVAILABLE_MESSAGE = "分销商结算账户未就绪，请确认人工核销后再清退";
    static final String PENDING_WITHDRAW_MESSAGE = "账户存在打款在途金额，禁止清退";

    @Bean
    public DistributorTerminationGuard distributorTerminationGuard(
            ObjectProvider<SettlementAccountFacade> settlementAccountFacadeProvider) {
        return (tenantId, distributorId, forceClearanceConfirmed) -> {
            SettlementAccountFacade facade = settlementAccountFacadeProvider.getIfAvailable();
            if (facade == null) {
                if (!forceClearanceConfirmed) {
                    throw new BusinessException(ErrorCode.CONFLICT, SETTLEMENT_UNAVAILABLE_MESSAGE);
                }
                return;
            }
            SettlementAccountSnapshot snapshot = facade.getAccountSnapshot(tenantId, distributorId);
            if (snapshot.hasPendingWithdraw()) {
                throw new BusinessException(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED, PENDING_WITHDRAW_MESSAGE);
            }
            if (!forceClearanceConfirmed && snapshot.hasAnyUnsettledBalance()) {
                throw new BusinessException(ErrorCode.CONFLICT, UNSETTLED_MESSAGE);
            }
        };
    }
}
