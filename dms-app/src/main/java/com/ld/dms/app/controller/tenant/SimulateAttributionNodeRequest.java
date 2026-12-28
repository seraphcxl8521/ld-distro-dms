package com.ld.dms.app.controller.tenant;

import com.ld.dms.commission.domain.AttributionChainNode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record SimulateAttributionNodeRequest(@NotNull(message = "分销商 ID 不能为空")
                                             @Min(value = 1, message = "分销商 ID 非法") Long distributorId,
                                             @NotNull(message = "等级序号不能为空")
                                             @Min(value = 1, message = "等级序号必须大于等于 1") Integer tierLevel) {

    AttributionChainNode toDomain() {
        return new AttributionChainNode(distributorId, tierLevel);
    }
}
