package com.ld.dms.integration.application.channel;

/**
 * 更新渠道配置命令：secret 为 null/blank 时保持原密文不变；
 * MALL_WEBHOOK 不允许通过本命令覆盖 appKey 或 secret（仅允许更新 extraConfigJson，轮换走 rotateSecret）。
 */
public record UpdateChannelCommand(String appKey, String secret, String extraConfigJson) {
}
