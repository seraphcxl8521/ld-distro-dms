package com.ld.dms.commission.infrastructure.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 正向分润明细实体（cms_commission_record，幂等唯一键，不设软删除）。
 */
@TableName("cms_commission_record")
public class CommissionRecordEntity extends BaseEntity {

    private Long tenantId;
    private Long orderId;
    private Long orderItemId;
    private Long beneficiaryDistributorId;
    private CommissionType commissionType;
    private Integer depthLevel;
    private Long commissionableAmount;
    private Integer rateBps;
    private Long commissionAmount;
    private Long reversedAmount;
    private CommissionStatus status;
    private LocalDateTime settledAt;
    private LocalDateTime reversedAt;

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public Long getOrderItemId() { return orderItemId; }
    public void setOrderItemId(Long orderItemId) { this.orderItemId = orderItemId; }
    public Long getBeneficiaryDistributorId() { return beneficiaryDistributorId; }
    public void setBeneficiaryDistributorId(Long beneficiaryDistributorId) { this.beneficiaryDistributorId = beneficiaryDistributorId; }
    public CommissionType getCommissionType() { return commissionType; }
    public void setCommissionType(CommissionType commissionType) { this.commissionType = commissionType; }
    public Integer getDepthLevel() { return depthLevel; }
    public void setDepthLevel(Integer depthLevel) { this.depthLevel = depthLevel; }
    public Long getCommissionableAmount() { return commissionableAmount; }
    public void setCommissionableAmount(Long commissionableAmount) { this.commissionableAmount = commissionableAmount; }
    public Integer getRateBps() { return rateBps; }
    public void setRateBps(Integer rateBps) { this.rateBps = rateBps; }
    public Long getCommissionAmount() { return commissionAmount; }
    public void setCommissionAmount(Long commissionAmount) { this.commissionAmount = commissionAmount; }
    public Long getReversedAmount() { return reversedAmount; }
    public void setReversedAmount(Long reversedAmount) { this.reversedAmount = reversedAmount; }
    public CommissionStatus getStatus() { return status; }
    public void setStatus(CommissionStatus status) { this.status = status; }
    public LocalDateTime getSettledAt() { return settledAt; }
    public void setSettledAt(LocalDateTime settledAt) { this.settledAt = settledAt; }
    public LocalDateTime getReversedAt() { return reversedAt; }
    public void setReversedAt(LocalDateTime reversedAt) { this.reversedAt = reversedAt; }
}
