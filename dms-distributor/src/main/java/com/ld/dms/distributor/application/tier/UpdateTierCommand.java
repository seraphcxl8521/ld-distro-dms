package com.ld.dms.distributor.application.tier;

/**
 * 更新分销商等级命令：整体覆盖等级编码、名称、数值与晋升规则；upgradeRule 为晋升规则 JSON 文本。
 */
public record UpdateTierCommand(String tierCode, String tierName, Integer tierLevel, String upgradeRule) {
}
