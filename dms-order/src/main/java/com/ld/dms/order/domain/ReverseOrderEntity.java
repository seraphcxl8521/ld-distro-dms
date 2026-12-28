package com.ld.dms.order.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 逆向售后单实体（ord_reverse_order，三态流转，不设软删除）。
 */
@TableName("ord_reverse_order")
public class ReverseOrderEntity extends BaseEntity {

    private Long tenantId;
    private String reverseNo;
    private String externalReverseNo;
    private Long orderId;
    private ReverseType reverseType;
    private ReverseOrderStatus status;
    private Long refundAmount;
    private Boolean hasItemDetail;
    private String itemsJson;
    private LocalDateTime appliedAt;
    private LocalDateTime refundedAt;
    private LocalDateTime closedAt;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getReverseNo() {
        return reverseNo;
    }

    public void setReverseNo(String reverseNo) {
        this.reverseNo = reverseNo;
    }

    public String getExternalReverseNo() {
        return externalReverseNo;
    }

    public void setExternalReverseNo(String externalReverseNo) {
        this.externalReverseNo = externalReverseNo;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public ReverseType getReverseType() {
        return reverseType;
    }

    public void setReverseType(ReverseType reverseType) {
        this.reverseType = reverseType;
    }

    public ReverseOrderStatus getStatus() {
        return status;
    }

    public void setStatus(ReverseOrderStatus status) {
        this.status = status;
    }

    public Long getRefundAmount() {
        return refundAmount;
    }

    public void setRefundAmount(Long refundAmount) {
        this.refundAmount = refundAmount;
    }

    public Boolean getHasItemDetail() {
        return hasItemDetail;
    }

    public void setHasItemDetail(Boolean hasItemDetail) {
        this.hasItemDetail = hasItemDetail;
    }

    public String getItemsJson() {
        return itemsJson;
    }

    public void setItemsJson(String itemsJson) {
        this.itemsJson = itemsJson;
    }

    public LocalDateTime getAppliedAt() {
        return appliedAt;
    }

    public void setAppliedAt(LocalDateTime appliedAt) {
        this.appliedAt = appliedAt;
    }

    public LocalDateTime getRefundedAt() {
        return refundedAt;
    }

    public void setRefundedAt(LocalDateTime refundedAt) {
        this.refundedAt = refundedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
    }
}
