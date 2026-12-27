package com.ld.dms.tenant.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

import java.time.LocalDateTime;

/**
 * RBAC 角色实体（tnt_role，支持软删除）。
 */
@TableName("tnt_role")
public class RoleEntity extends BaseEntity {

    private Long tenantId;
    private String roleCode;
    private String roleName;
    private String permissionCodesJson;
    private LocalDateTime deletedAt;
    private Long deleteToken;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public String getRoleName() {
        return roleName;
    }

    public void setRoleName(String roleName) {
        this.roleName = roleName;
    }

    public String getPermissionCodesJson() {
        return permissionCodesJson;
    }

    public void setPermissionCodesJson(String permissionCodesJson) {
        this.permissionCodesJson = permissionCodesJson;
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
