package com.ld.dms.settlement.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 打款执行单实体（stl_payout_order，支持失败重试，不设软删除）。
 */
@TableName("stl_payout_order")
public class PayoutOrderEntity extends BaseEntity {

    private Long tenantId;
    private String payoutNo;
    private Long withdrawalId;
    private Integer attemptNo;
    private PayoutChannel payoutChannel;
    private Long amount;
    private String channelTradeNo;
    private PayoutOrderStatus status;
    private String failCode;
    private String failMessage;
    private LocalDateTime nextQueryAt;
    private LocalDateTime paidAt;
    private LocalDateTime failedAt;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getPayoutNo() {
        return payoutNo;
    }

    public void setPayoutNo(String payoutNo) {
        this.payoutNo = payoutNo;
    }

    public Long getWithdrawalId() {
        return withdrawalId;
    }

    public void setWithdrawalId(Long withdrawalId) {
        this.withdrawalId = withdrawalId;
    }

    public Integer getAttemptNo() {
        return attemptNo;
    }

    public void setAttemptNo(Integer attemptNo) {
        this.attemptNo = attemptNo;
    }

    public PayoutChannel getPayoutChannel() {
        return payoutChannel;
    }

    public void setPayoutChannel(PayoutChannel payoutChannel) {
        this.payoutChannel = payoutChannel;
    }

    public Long getAmount() {
        return amount;
    }

    public void setAmount(Long amount) {
        this.amount = amount;
    }

    public String getChannelTradeNo() {
        return channelTradeNo;
    }

    public void setChannelTradeNo(String channelTradeNo) {
        this.channelTradeNo = channelTradeNo;
    }

    public PayoutOrderStatus getStatus() {
        return status;
    }

    public void setStatus(PayoutOrderStatus status) {
        this.status = status;
    }

    public String getFailCode() {
        return failCode;
    }

    public void setFailCode(String failCode) {
        this.failCode = failCode;
    }

    public String getFailMessage() {
        return failMessage;
    }

    public void setFailMessage(String failMessage) {
        this.failMessage = failMessage;
    }

    public LocalDateTime getNextQueryAt() {
        return nextQueryAt;
    }

    public void setNextQueryAt(LocalDateTime nextQueryAt) {
        this.nextQueryAt = nextQueryAt;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public LocalDateTime getFailedAt() {
        return failedAt;
    }

    public void setFailedAt(LocalDateTime failedAt) {
        this.failedAt = failedAt;
    }
}
