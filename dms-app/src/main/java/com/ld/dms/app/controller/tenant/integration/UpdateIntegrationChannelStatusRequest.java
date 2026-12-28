package com.ld.dms.app.controller.tenant.integration;

import com.ld.dms.integration.domain.ChannelStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateIntegrationChannelStatusRequest(
        @NotNull(message = "渠道状态不能为空") ChannelStatus status) {
}
