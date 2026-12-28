package com.ld.dms.app.controller.tenant.integration;

import com.ld.dms.integration.domain.ChannelType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateIntegrationChannelRequest(
        @NotNull(message = "渠道类型不能为空") ChannelType channelType,
        @NotBlank(message = "渠道编码不能为空")
        @Pattern(regexp = "^[A-Za-z0-9_-]{2,64}$", message = "渠道编码须为 2-64 位字母、数字、下划线或连字符")
        String channelCode,
        @Size(max = 1024, message = "AppKey 长度不能超过 1024") String appKey,
        @Size(max = 2048, message = "密钥长度不能超过 2048") String secret,
        String extraConfigJson) {
}
