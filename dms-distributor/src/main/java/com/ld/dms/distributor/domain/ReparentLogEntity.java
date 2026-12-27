package com.ld.dms.distributor.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 分销商移线审计日志实体（dst_reparent_log，只追加不可删除）。
 */
@TableName("dst_reparent_log")
public class ReparentLogEntity extends BaseEntity {

    private Long tenantId;
    private Long distributorId;
    private Long oldParentId;
    private Long newParentId;
    private String oldAncestorPath;
    private String newAncestorPath;
    private Integer affectedSubtreeCount;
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

    public Long getOldParentId() {
        return oldParentId;
    }

    public void setOldParentId(Long oldParentId) {
        this.oldParentId = oldParentId;
    }

    public Long getNewParentId() {
        return newParentId;
    }

    public void setNewParentId(Long newParentId) {
        this.newParentId = newParentId;
    }

    public String getOldAncestorPath() {
        return oldAncestorPath;
    }

    public void setOldAncestorPath(String oldAncestorPath) {
        this.oldAncestorPath = oldAncestorPath;
    }

    public String getNewAncestorPath() {
        return newAncestorPath;
    }

    public void setNewAncestorPath(String newAncestorPath) {
        this.newAncestorPath = newAncestorPath;
    }

    public Integer getAffectedSubtreeCount() {
        return affectedSubtreeCount;
    }

    public void setAffectedSubtreeCount(Integer affectedSubtreeCount) {
        this.affectedSubtreeCount = affectedSubtreeCount;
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
