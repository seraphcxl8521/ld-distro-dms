package com.ld.dms.app.controller.tenant;

import com.ld.dms.commission.application.rule.SimulateCommissionResult;

import java.util.List;

public record SimulateCommissionResponse(List<SimulateCommissionLineResponse> lines,
                                         long totalCommissionCents) {

    static SimulateCommissionResponse from(SimulateCommissionResult result) {
        return new SimulateCommissionResponse(
                result.lines().stream().map(SimulateCommissionLineResponse::from).toList(),
                result.totalCommission().cents());
    }
}
