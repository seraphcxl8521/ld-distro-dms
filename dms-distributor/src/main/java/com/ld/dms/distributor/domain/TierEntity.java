package com.ld.dms.distributor.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 分销商等级与晋升规则实体（dst_tier，支持软删除）。
 */
@TableName("dst_tier")
public class TierEntity extends BaseEntity {

    private Long tenantId;
    private String tierCode;
    private String tierName;
    private Integer tierLevel;
    private String upgradeRuleJson;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getTierCode() {
        return tierCode;
    }

    public void setTierCode(String tierCode) {
        this.tierCode = tierCode;
    }

    public String getTierName() {
        return tierName;
    }

    public void setTierName(String tierName) {
        this.tierName = tierName;
    }

    public Integer getTierLevel() {
        return tierLevel;
    }

    public void setTierLevel(Integer tierLevel) {
        this.tierLevel = tierLevel;
    }

    public String getUpgradeRuleJson() {
        return upgradeRuleJson;
    }

    public void setUpgradeRuleJson(String upgradeRuleJson) {
        this.upgradeRuleJson = upgradeRuleJson;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }

    public Long getDeleteToken() {
        return deleteToken;
    }

    public void setDeleteToken(Long deleteToken) {
        this.deleteToken = deleteToken;
    }
}
