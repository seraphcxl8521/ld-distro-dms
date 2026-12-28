package com.ld.dms.integration.application.channel;

import com.ld.dms.integration.domain.ChannelType;

/**
 * 创建渠道配置命令：MALL_WEBHOOK 时 appKey 与 secret 由服务端生成（入参忽略）；
 * PAYOUT_* 时 appKey 与 secret 必填，由租户录入第三方平台颁发的凭据。
 */
public record CreateChannelCommand(ChannelType channelType,
                                   String channelCode,
                                   String appKey,
                                   String secret,
                                   String extraConfigJson) {
}
