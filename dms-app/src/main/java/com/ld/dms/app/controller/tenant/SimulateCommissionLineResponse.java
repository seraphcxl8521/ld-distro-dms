package com.ld.dms.app.controller.tenant;

import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionLine;
import com.ld.dms.commission.domain.CommissionType;

public record SimulateCommissionLineResponse(long orderId,
                                             long orderItemId,
                                             long beneficiaryDistributorId,
                                             CommissionType commissionType,
                                             int depthLevel,
                                             CalculationMode calculationMode,
                                             long commissionableAmountCents,
                                             int rateBps,
                                             long commissionAmountCents) {

    static SimulateCommissionLineResponse from(CommissionLine line) {
        return new SimulateCommissionLineResponse(line.orderId(), line.orderItemId(),
                line.beneficiaryDistributorId(), line.commissionType(), line.depthLevel(),
                line.calculationMode(), line.commissionableAmount().cents(),
                line.rateBps().value(), line.commissionAmount().cents());
    }
}
