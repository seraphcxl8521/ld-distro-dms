package com.ld.dms.tenant.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 租户业务规则总配置实体（tnt_tenant_setting，与租户 1:1，支持软删除）。
 */
@TableName("tnt_tenant_setting")
public class TenantSettingEntity extends BaseEntity {

    private Long tenantId;
    private Boolean autoApproveDistributor;
    private Boolean selfPurchaseCommission;
    private Integer settlementWindowDays;
    private Integer maxCommissionDepth;
    private Long withdrawMinAmount;
    private Integer withdrawFeeRateBps;
    private Long withdrawAutoApproveLimit;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Boolean getAutoApproveDistributor() {
        return autoApproveDistributor;
    }

    public void setAutoApproveDistributor(Boolean autoApproveDistributor) {
        this.autoApproveDistributor = autoApproveDistributor;
    }

    public Boolean getSelfPurchaseCommission() {
        return selfPurchaseCommission;
    }

    public void setSelfPurchaseCommission(Boolean selfPurchaseCommission) {
        this.selfPurchaseCommission = selfPurchaseCommission;
    }

    public Integer getSettlementWindowDays() {
        return settlementWindowDays;
    }

    public void setSettlementWindowDays(Integer settlementWindowDays) {
        this.settlementWindowDays = settlementWindowDays;
    }

    public Integer getMaxCommissionDepth() {
        return maxCommissionDepth;
    }

    public void setMaxCommissionDepth(Integer maxCommissionDepth) {
        this.maxCommissionDepth = maxCommissionDepth;
    }

    public Long getWithdrawMinAmount() {
        return withdrawMinAmount;
    }

    public void setWithdrawMinAmount(Long withdrawMinAmount) {
        this.withdrawMinAmount = withdrawMinAmount;
    }

    public Integer getWithdrawFeeRateBps() {
        return withdrawFeeRateBps;
    }

    public void setWithdrawFeeRateBps(Integer withdrawFeeRateBps) {
        this.withdrawFeeRateBps = withdrawFeeRateBps;
    }

    public Long getWithdrawAutoApproveLimit() {
        return withdrawAutoApproveLimit;
    }

    public void setWithdrawAutoApproveLimit(Long withdrawAutoApproveLimit) {
        this.withdrawAutoApproveLimit = withdrawAutoApproveLimit;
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
