package com.ld.dms.distributor.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 分销商晋升与人工调级日志实体（dst_tier_change_log，只追加不可删除）。
 */
@TableName("dst_tier_change_log")
public class TierChangeLogEntity extends BaseEntity {

    private Long tenantId;
    private Long distributorId;
    private Long oldTierId;
    private Long newTierId;
    private TierChangeType changeType;
    private Long triggerOrderId;
    private String reason;
    private Long operatorId;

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

    public Long getOldTierId() {
        return oldTierId;
    }

    public void setOldTierId(Long oldTierId) {
        this.oldTierId = oldTierId;
    }

    public Long getNewTierId() {
        return newTierId;
    }

    public void setNewTierId(Long newTierId) {
        this.newTierId = newTierId;
    }

    public TierChangeType getChangeType() {
        return changeType;
    }

    public void setChangeType(TierChangeType changeType) {
        this.changeType = changeType;
    }

    public Long getTriggerOrderId() {
        return triggerOrderId;
    }

    public void setTriggerOrderId(Long triggerOrderId) {
        this.triggerOrderId = triggerOrderId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Long getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(Long operatorId) {
        this.operatorId = operatorId;
    }
}
