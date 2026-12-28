package com.ld.dms.integration.application.channel;

/**
 * 渠道创建/轮换结果：仅 MALL_WEBHOOK 创建与轮换时一次性返回明文 plainSecret；
 * PAYOUT_* 创建时 plainSecret 为 null（永不回显）。
 */
public record ChannelSecretCreatedView(ChannelConfigView channel, String plainSecret) {
}
