package com.ld.dms.integration.domain;

/**
 * 外部渠道类型：入站商城回调与出站打款通道。
 */
public enum ChannelType {
    MALL_WEBHOOK,
    PAYOUT_WECHAT,
    PAYOUT_ALIPAY,
    PAYOUT_BANK;

    /**
     * 是否为出站打款通道。
     */
    public boolean isPayout() {
        return this != MALL_WEBHOOK;
    }

    /**
     * 是否为入站商城回调渠道。
     */
    public boolean isMallWebhook() {
        return this == MALL_WEBHOOK;
    }
}
