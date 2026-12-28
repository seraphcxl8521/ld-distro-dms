package com.ld.dms.settlement.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 资金流水账本实体（stl_ledger_entry，Append-Only，不设软删除）。
 */
@TableName("stl_ledger_entry")
public class LedgerEntryEntity extends BaseEntity {

    private Long tenantId;
    private Long accountId;
    private Long distributorId;
    private String idempotencyKey;
    private LedgerBizType bizType;
    private String bizNo;
    private SettlementBucket bucket;
    private Long deltaAmount;
    private Long balanceBefore;
    private Long balanceAfter;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }

    public Long getDistributorId() {
        return distributorId;
    }

    public void setDistributorId(Long distributorId) {
        this.distributorId = distributorId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public LedgerBizType getBizType() {
        return bizType;
    }

    public void setBizType(LedgerBizType bizType) {
        this.bizType = bizType;
    }

    public String getBizNo() {
        return bizNo;
    }

    public void setBizNo(String bizNo) {
        this.bizNo = bizNo;
    }

    public SettlementBucket getBucket() {
        return bucket;
    }

    public void setBucket(SettlementBucket bucket) {
        this.bucket = bucket;
    }

    public Long getDeltaAmount() {
        return deltaAmount;
    }

    public void setDeltaAmount(Long deltaAmount) {
        this.deltaAmount = deltaAmount;
    }

    public Long getBalanceBefore() {
        return balanceBefore;
    }

    public void setBalanceBefore(Long balanceBefore) {
        this.balanceBefore = balanceBefore;
    }

    public Long getBalanceAfter() {
        return balanceAfter;
    }

    public void setBalanceAfter(Long balanceAfter) {
        this.balanceAfter = balanceAfter;
    }
}
