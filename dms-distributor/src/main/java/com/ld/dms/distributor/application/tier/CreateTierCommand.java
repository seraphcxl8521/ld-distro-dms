package com.ld.dms.distributor.application.tier;

/**
 * 创建分销商等级命令：upgradeRule 为晋升规则 JSON 文本（可为空，表示不限制），经 UpgradeRuleCodec 校验并规范化为空规则。
 */
public record CreateTierCommand(String tierCode, String tierName, Integer tierLevel, String upgradeRule) {
}
