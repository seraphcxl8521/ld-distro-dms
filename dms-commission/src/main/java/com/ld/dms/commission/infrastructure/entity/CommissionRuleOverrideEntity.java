package com.ld.dms.commission.infrastructure.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 外部 SKU/类目分润覆盖规则实体（cms_rule_item_override，支持软删除）。
 */
@TableName("cms_rule_item_override")
public class CommissionRuleOverrideEntity extends BaseEntity {

    private Long tenantId;
    private Long ruleId;
    private OverrideScopeType scopeType;
    private String externalTargetId;
    private Boolean participate;
    private String overrideConfigJson;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getRuleId() { return ruleId; }
    public void setRuleId(Long ruleId) { this.ruleId = ruleId; }
    public OverrideScopeType getScopeType() { return scopeType; }
    public void setScopeType(OverrideScopeType scopeType) { this.scopeType = scopeType; }
    public String getExternalTargetId() { return externalTargetId; }
    public void setExternalTargetId(String externalTargetId) { this.externalTargetId = externalTargetId; }
    public Boolean getParticipate() { return participate; }
    public void setParticipate(Boolean participate) { this.participate = participate; }
    public String getOverrideConfigJson() { return overrideConfigJson; }
    public void setOverrideConfigJson(String overrideConfigJson) { this.overrideConfigJson = overrideConfigJson; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
    public Long getDeleteToken() { return deleteToken; }
    public void setDeleteToken(Long deleteToken) { this.deleteToken = deleteToken; }
}
