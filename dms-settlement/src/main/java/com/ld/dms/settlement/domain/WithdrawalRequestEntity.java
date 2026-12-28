package com.ld.dms.settlement.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 提现申请单实体（stl_withdrawal_request，不设软删除）。
 */
@TableName("stl_withdrawal_request")
public class WithdrawalRequestEntity extends BaseEntity {

    private Long tenantId;
    private String withdrawNo;
    private Long distributorId;
    private Long accountId;
    private Long applyAmount;
    private Long feeAmount;
    private Long actualAmount;
    private PayoutChannel payoutChannel;
    private String payeeInfoEncrypted;
    private String payeeInfoMasked;
    private WithdrawalStatus status;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private LocalDateTime paidAt;
    private LocalDateTime terminatedAt;
    private String rejectOrTerminateReason;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getWithdrawNo() {
        return withdrawNo;
    }

    public void setWithdrawNo(String withdrawNo) {
        this.withdrawNo = withdrawNo;
    }

    public Long getDistributorId() {
        return distributorId;
    }

    public void setDistributorId(Long distributorId) {
        this.distributorId = distributorId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }

    public Long getApplyAmount() {
        return applyAmount;
    }

    public void setApplyAmount(Long applyAmount) {
        this.applyAmount = applyAmount;
    }

    public Long getFeeAmount() {
        return feeAmount;
    }

    public void setFeeAmount(Long feeAmount) {
        this.feeAmount = feeAmount;
    }

    public Long getActualAmount() {
        return actualAmount;
    }

    public void setActualAmount(Long actualAmount) {
        this.actualAmount = actualAmount;
    }

    public PayoutChannel getPayoutChannel() {
        return payoutChannel;
    }

    public void setPayoutChannel(PayoutChannel payoutChannel) {
        this.payoutChannel = payoutChannel;
    }

    public String getPayeeInfoEncrypted() {
        return payeeInfoEncrypted;
    }

    public void setPayeeInfoEncrypted(String payeeInfoEncrypted) {
        this.payeeInfoEncrypted = payeeInfoEncrypted;
    }

    public String getPayeeInfoMasked() {
        return payeeInfoMasked;
    }

    public void setPayeeInfoMasked(String payeeInfoMasked) {
        this.payeeInfoMasked = payeeInfoMasked;
    }

    public WithdrawalStatus getStatus() {
        return status;
    }

    public void setStatus(WithdrawalStatus status) {
        this.status = status;
    }

    public Long getReviewerId() {
        return reviewerId;
    }

    public void setReviewerId(Long reviewerId) {
        this.reviewerId = reviewerId;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(LocalDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public LocalDateTime getTerminatedAt() {
        return terminatedAt;
    }

    public void setTerminatedAt(LocalDateTime terminatedAt) {
        this.terminatedAt = terminatedAt;
    }

    public String getRejectOrTerminateReason() {
        return rejectOrTerminateReason;
    }

    public void setRejectOrTerminateReason(String rejectOrTerminateReason) {
        this.rejectOrTerminateReason = rejectOrTerminateReason;
    }
}
