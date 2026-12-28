package com.ld.dms.commission.application.rule;

import com.ld.dms.commission.domain.CommissionLine;
import com.ld.dms.common.money.Money;

import java.util.List;

/**
 * 纯内存试算结果：逐行分润明细与总佣金合计。
 */
public record SimulateCommissionResult(List<CommissionLine> lines, Money totalCommission) {

    public SimulateCommissionResult {
        lines = lines == null ? List.of() : List.copyOf(lines);
        totalCommission = totalCommission == null ? Money.ZERO : totalCommission;
    }
}
