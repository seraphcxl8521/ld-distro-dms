package com.ld.dms.tenant.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 平台超管与租户运营账号实体（tnt_user，tenant_id=0 表示平台超管，支持软删除）。
 */
@TableName("tnt_user")
public class UserEntity extends BaseEntity {

    private Long tenantId;
    private AccountType accountType;
    private String username;
    private String passwordHash;
    private String mobileEncrypted;
    private String mobileHash;
    private String mobileMasked;
    private UserStatus status;
    private Integer tokenVersion;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public void setAccountType(AccountType accountType) {
        this.accountType = accountType;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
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

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }

    public Integer getTokenVersion() {
        return tokenVersion;
    }

    public void setTokenVersion(Integer tokenVersion) {
        this.tokenVersion = tokenVersion;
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
