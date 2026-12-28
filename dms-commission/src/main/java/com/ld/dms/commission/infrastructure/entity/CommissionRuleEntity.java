package com.ld.dms.commission.infrastructure.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 租户分润规则方案实体（cms_rule，支持软删除）。
 */
@TableName("cms_rule")
public class CommissionRuleEntity extends BaseEntity {

    private Long tenantId;
    private String ruleName;
    private Integer version;
    private CommissionStrategyType strategyType;
    private String ruleConfigJson;
    private Boolean isDefault;
    private RuleStatus status;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getRuleName() { return ruleName; }
    public void setRuleName(String ruleName) { this.ruleName = ruleName; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public CommissionStrategyType getStrategyType() { return strategyType; }
    public void setStrategyType(CommissionStrategyType strategyType) { this.strategyType = strategyType; }
    public String getRuleConfigJson() { return ruleConfigJson; }
    public void setRuleConfigJson(String ruleConfigJson) { this.ruleConfigJson = ruleConfigJson; }
    public Boolean getIsDefault() { return isDefault; }
    public void setIsDefault(Boolean isDefault) { this.isDefault = isDefault; }
    public RuleStatus getStatus() { return status; }
    public void setStatus(RuleStatus status) { this.status = status; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
    public Long getDeleteToken() { return deleteToken; }
    public void setDeleteToken(Long deleteToken) { this.deleteToken = deleteToken; }
}
