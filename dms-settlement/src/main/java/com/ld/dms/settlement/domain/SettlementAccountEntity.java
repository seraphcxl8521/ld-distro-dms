package com.ld.dms.settlement.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 分销商结算账户实体（stl_account，四余额列非负，不设软删除）。
 */
@TableName("stl_account")
public class SettlementAccountEntity extends BaseEntity {

    private Long tenantId;
    private Long distributorId;
    private Long frozenAmount;
    private Long withdrawableAmount;
    private Long pendingWithdrawAmount;
    private Long arrearsAmount;
    @Version
    private Integer version;
    private SettlementAccountStatus status;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getDistributorId() {
        return distributorId;
    }

    public void setDistributorId(Long distributorId) {
        this.distributorId = distributorId;
    }

    public Long getFrozenAmount() {
        return frozenAmount;
    }

    public void setFrozenAmount(Long frozenAmount) {
        this.frozenAmount = frozenAmount;
    }

    public Long getWithdrawableAmount() {
        return withdrawableAmount;
    }

    public void setWithdrawableAmount(Long withdrawableAmount) {
        this.withdrawableAmount = withdrawableAmount;
    }

    public Long getPendingWithdrawAmount() {
        return pendingWithdrawAmount;
    }

    public void setPendingWithdrawAmount(Long pendingWithdrawAmount) {
        this.pendingWithdrawAmount = pendingWithdrawAmount;
    }

    public Long getArrearsAmount() {
        return arrearsAmount;
    }

    public void setArrearsAmount(Long arrearsAmount) {
        this.arrearsAmount = arrearsAmount;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    public SettlementAccountStatus getStatus() {
        return status;
    }

    public void setStatus(SettlementAccountStatus status) {
        this.status = status;
    }
}
