package com.ld.dms.app.controller.tenant.integration;

import jakarta.validation.constraints.Size;

public record UpdateIntegrationChannelRequest(
        @Size(max = 1024, message = "AppKey 长度不能超过 1024") String appKey,
        @Size(max = 2048, message = "密钥长度不能超过 2048") String secret,
        String extraConfigJson) {
}
