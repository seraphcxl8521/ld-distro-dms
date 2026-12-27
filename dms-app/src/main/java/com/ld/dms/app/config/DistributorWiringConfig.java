package com.ld.dms.app.config;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.money.Money;
import com.ld.dms.distributor.api.DistributorTerminationGuard;
import com.ld.dms.settlement.api.SettlementAccountFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DistributorWiringConfig {

    static final String UNSETTLED_MESSAGE = "分销商存在未结余额或待抵扣欠款，请先结清或确认人工核销";
    static final String SETTLEMENT_UNAVAILABLE_MESSAGE = "分销商结算账户未就绪，请确认人工核销后再清退";

    @Bean
    public DistributorTerminationGuard distributorTerminationGuard(
            ObjectProvider<SettlementAccountFacade> settlementAccountFacadeProvider) {
        return (tenantId, distributorId, forceClearanceConfirmed) -> {
            if (forceClearanceConfirmed) {
                return;
            }
            SettlementAccountFacade facade = settlementAccountFacadeProvider.getIfAvailable();
            if (facade == null) {
                throw new BusinessException(ErrorCode.CONFLICT, SETTLEMENT_UNAVAILABLE_MESSAGE);
            }
            if (facade.hasArrears(tenantId, distributorId)) {
                throw new BusinessException(ErrorCode.CONFLICT, UNSETTLED_MESSAGE);
            }
            Money withdrawable = facade.withdrawableAmount(tenantId, distributorId);
            if (withdrawable != null && withdrawable.cents() > 0) {
                throw new BusinessException(ErrorCode.CONFLICT, UNSETTLED_MESSAGE);
            }
        };
    }
}
