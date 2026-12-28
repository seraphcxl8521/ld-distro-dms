package com.ld.dms.integration.application.channel;

import com.ld.dms.integration.domain.ChannelStatus;
import com.ld.dms.integration.domain.ChannelType;

import java.time.LocalDateTime;

/**
 * 渠道配置视图：永不包含明文或密文 secret，仅以 secretConfigured 标识是否已配置。
 */
public record ChannelConfigView(long id,
                                ChannelType channelType,
                                String channelCode,
                                String appKey,
                                boolean secretConfigured,
                                String extraConfigJson,
                                ChannelStatus status,
                                LocalDateTime createdAt,
                                LocalDateTime updatedAt) {
}
