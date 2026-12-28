package com.ld.dms.order.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 正向分销订单主表实体（ord_distribution_order，不可变单据，不设软删除）。
 */
@TableName("ord_distribution_order")
public class DistributionOrderEntity extends BaseEntity {

    private Long tenantId;
    private String orderNo;
    private String externalOrderNo;
    private String channelCode;
    private Long distributorId;
    private String buyerExternalId;
    private Boolean isSelfPurchase;
    private Long totalPaidAmount;
    private Long freightAmount;
    private Long commissionableAmount;
    private Long refundedAmount;
    private OrderStatus orderStatus;
    private Boolean settlementHold;
    private LocalDateTime paidAt;
    private LocalDateTime shippedAt;
    private LocalDateTime receivedAt;
    private LocalDateTime expectedSettleAt;
    private LocalDateTime settledAt;
    private LocalDateTime closedAt;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public String getExternalOrderNo() {
        return externalOrderNo;
    }

    public void setExternalOrderNo(String externalOrderNo) {
        this.externalOrderNo = externalOrderNo;
    }

    public String getChannelCode() {
        return channelCode;
    }

    public void setChannelCode(String channelCode) {
        this.channelCode = channelCode;
    }

    public Long getDistributorId() {
        return distributorId;
    }

    public void setDistributorId(Long distributorId) {
        this.distributorId = distributorId;
    }

    public String getBuyerExternalId() {
        return buyerExternalId;
    }

    public void setBuyerExternalId(String buyerExternalId) {
        this.buyerExternalId = buyerExternalId;
    }

    public Boolean getIsSelfPurchase() {
        return isSelfPurchase;
    }

    public void setIsSelfPurchase(Boolean isSelfPurchase) {
        this.isSelfPurchase = isSelfPurchase;
    }

    public Long getTotalPaidAmount() {
        return totalPaidAmount;
    }

    public void setTotalPaidAmount(Long totalPaidAmount) {
        this.totalPaidAmount = totalPaidAmount;
    }

    public Long getFreightAmount() {
        return freightAmount;
    }

    public void setFreightAmount(Long freightAmount) {
        this.freightAmount = freightAmount;
    }

    public Long getCommissionableAmount() {
        return commissionableAmount;
    }

    public void setCommissionableAmount(Long commissionableAmount) {
        this.commissionableAmount = commissionableAmount;
    }

    public Long getRefundedAmount() {
        return refundedAmount;
    }

    public void setRefundedAmount(Long refundedAmount) {
        this.refundedAmount = refundedAmount;
    }

    public OrderStatus getOrderStatus() {
        return orderStatus;
    }

    public void setOrderStatus(OrderStatus orderStatus) {
        this.orderStatus = orderStatus;
    }

    public Boolean getSettlementHold() {
        return settlementHold;
    }

    public void setSettlementHold(Boolean settlementHold) {
        this.settlementHold = settlementHold;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public LocalDateTime getShippedAt() {
        return shippedAt;
    }

    public void setShippedAt(LocalDateTime shippedAt) {
        this.shippedAt = shippedAt;
    }

    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(LocalDateTime receivedAt) {
        this.receivedAt = receivedAt;
    }

    public LocalDateTime getExpectedSettleAt() {
        return expectedSettleAt;
    }

    public void setExpectedSettleAt(LocalDateTime expectedSettleAt) {
        this.expectedSettleAt = expectedSettleAt;
    }

    public LocalDateTime getSettledAt() {
        return settledAt;
    }

    public void setSettledAt(LocalDateTime settledAt) {
        this.settledAt = settledAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
    }
}
