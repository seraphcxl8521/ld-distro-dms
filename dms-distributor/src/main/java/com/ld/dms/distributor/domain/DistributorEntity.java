package com.ld.dms.distributor.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 分销商主表与物化路径层级树实体（dst_distributor，支持软删除）。
 */
@TableName("dst_distributor")
public class DistributorEntity extends BaseEntity {

    private Long tenantId;
    private String distributorNo;
    private String inviteCode;
    private String mobileEncrypted;
    private String mobileHash;
    private String mobileMasked;
    private String passwordHash;
    private String wxOpenid;
    private String nickname;
    private Long parentId;
    private String ancestorPath;
    private Integer depth;
    private Long tierId;
    private Integer tierLevel;
    private DistributorStatus status;
    private Long settledSalesAmount;
    private Integer settledOrderCount;
    private Integer directActiveCount;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getDistributorNo() {
        return distributorNo;
    }

    public void setDistributorNo(String distributorNo) {
        this.distributorNo = distributorNo;
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public void setInviteCode(String inviteCode) {
        this.inviteCode = inviteCode;
    }

    public String getMobileEncrypted() {
        return mobileEncrypted;
    }

    public void setMobileEncrypted(String mobileEncrypted) {
        this.mobileEncrypted = mobileEncrypted;
    }

    public String getMobileHash() {
        return mobileHash;
    }

    public void setMobileHash(String mobileHash) {
        this.mobileHash = mobileHash;
    }

    public String getMobileMasked() {
        return mobileMasked;
    }

    public void setMobileMasked(String mobileMasked) {
        this.mobileMasked = mobileMasked;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getWxOpenid() {
        return wxOpenid;
    }

    public void setWxOpenid(String wxOpenid) {
        this.wxOpenid = wxOpenid;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public String getAncestorPath() {
        return ancestorPath;
    }

    public void setAncestorPath(String ancestorPath) {
        this.ancestorPath = ancestorPath;
    }

    public Integer getDepth() {
        return depth;
    }

    public void setDepth(Integer depth) {
        this.depth = depth;
    }

    public Long getTierId() {
        return tierId;
    }

    public void setTierId(Long tierId) {
        this.tierId = tierId;
    }

    public Integer getTierLevel() {
        return tierLevel;
    }

    public void setTierLevel(Integer tierLevel) {
        this.tierLevel = tierLevel;
    }

    public DistributorStatus getStatus() {
        return status;
    }

    public void setStatus(DistributorStatus status) {
        this.status = status;
    }

    public Long getSettledSalesAmount() {
        return settledSalesAmount;
    }

    public void setSettledSalesAmount(Long settledSalesAmount) {
        this.settledSalesAmount = settledSalesAmount;
    }

    public Integer getSettledOrderCount() {
        return settledOrderCount;
    }

    public void setSettledOrderCount(Integer settledOrderCount) {
        this.settledOrderCount = settledOrderCount;
    }

    public Integer getDirectActiveCount() {
        return directActiveCount;
    }

    public void setDirectActiveCount(Integer directActiveCount) {
        this.directActiveCount = directActiveCount;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }

    public Long getDeleteToken() {
        return deleteToken;
    }

    public void setDeleteToken(Long deleteToken) {
        this.deleteToken = deleteToken;
    }
}
