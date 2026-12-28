package com.ld.dms.commission.infrastructure.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 分润冲正流水实体（cms_commission_reversal，Append-Only，不设软删除）。
 */
@TableName("cms_commission_reversal")
public class CommissionReversalEntity extends BaseEntity {

    private Long tenantId;
    private Long reverseOrderId;
    private Long orderId;
    private Long orderItemId;
    private Long commissionRecordId;
    private Long beneficiaryDistributorId;
    private Long reversalAmount;
    private ReversalSourceStatus sourceStatus;

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getReverseOrderId() { return reverseOrderId; }
    public void setReverseOrderId(Long reverseOrderId) { this.reverseOrderId = reverseOrderId; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public Long getOrderItemId() { return orderItemId; }
    public void setOrderItemId(Long orderItemId) { this.orderItemId = orderItemId; }
    public Long getCommissionRecordId() { return commissionRecordId; }
    public void setCommissionRecordId(Long commissionRecordId) { this.commissionRecordId = commissionRecordId; }
    public Long getBeneficiaryDistributorId() { return beneficiaryDistributorId; }
    public void setBeneficiaryDistributorId(Long beneficiaryDistributorId) { this.beneficiaryDistributorId = beneficiaryDistributorId; }
    public Long getReversalAmount() { return reversalAmount; }
    public void setReversalAmount(Long reversalAmount) { this.reversalAmount = reversalAmount; }
    public ReversalSourceStatus getSourceStatus() { return sourceStatus; }
    public void setSourceStatus(ReversalSourceStatus sourceStatus) { this.sourceStatus = sourceStatus; }
}
