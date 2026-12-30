package com.ld.dms.tenant.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * 平台租户主表实体（tnt_tenant，平台元表，无 tenant_id，支持软删除）。
 */
@TableName("tnt_tenant")
public class TenantEntity extends BaseEntity {

    private String tenantCode;
    private String tenantName;
    private String logoUrl;
    private String themeColor;
    private TenantStatus status;
    private String contactName;
    private String contactPhoneEncrypted;
    private String contactPhoneMasked;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public String getTenantCode() {
        return tenantCode;
    }

    public void setTenantCode(String tenantCode) {
        this.tenantCode = tenantCode;
    }

    public String getTenantName() {
        return tenantName;
    }

    public void setTenantName(String tenantName) {
        this.tenantName = tenantName;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public String getThemeColor() {
        return themeColor;
    }

    public void setThemeColor(String themeColor) {
        this.themeColor = themeColor;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public void setStatus(TenantStatus status) {
        this.status = status;
    }

    public String getContactName() {
        return contactName;
    }

    public void setContactName(String contactName) {
        this.contactName = contactName;
    }

    public String getContactPhoneEncrypted() {
        return contactPhoneEncrypted;
    }

    public void setContactPhoneEncrypted(String contactPhoneEncrypted) {
        this.contactPhoneEncrypted = contactPhoneEncrypted;
    }

    public String getContactPhoneMasked() {
        return contactPhoneMasked;
    }

    public void setContactPhoneMasked(String contactPhoneMasked) {
        this.contactPhoneMasked = contactPhoneMasked;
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
