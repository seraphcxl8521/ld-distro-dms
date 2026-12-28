package com.ld.dms.app.controller.tenant;

import com.ld.dms.commission.application.rule.SimulateCommissionCommand;
import com.ld.dms.commission.domain.AttributionChainNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SimulateCommissionRequest(String externalSkuId,
                                        String externalCategoryId,
                                        @NotNull(message = "数量不能为空")
                                        @Min(value = 1, message = "数量必须大于等于 1") Integer quantity,
                                        @NotNull(message = "分润基数不能为空")
                                        @Min(value = 0, message = "分润基数不能为负数") Long commissionableAmountCents,
                                        Boolean selfPurchase,
                                        List<@Valid SimulateAttributionNodeRequest> attributionChain) {

    SimulateCommissionCommand toCommand() {
        List<AttributionChainNode> chain = attributionChain == null
                ? List.of()
                : attributionChain.stream().map(SimulateAttributionNodeRequest::toDomain).toList();
        return new SimulateCommissionCommand(externalSkuId, externalCategoryId, quantity,
                commissionableAmountCents, Boolean.TRUE.equals(selfPurchase), chain);
    }
}
