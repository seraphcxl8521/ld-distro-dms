package com.ld.dms.distributor.application.tier;

import com.ld.dms.distributor.domain.UpgradeRule;

import java.time.LocalDateTime;

/**
 * 分销商等级视图：展示等级编码、名称、数值与解析后的晋升规则。
 */
public record TierView(long id,
                       String tierCode,
                       String tierName,
                       int tierLevel,
                       UpgradeRule upgradeRule,
                       LocalDateTime createdAt,
                       LocalDateTime updatedAt) {
}
