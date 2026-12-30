package com.ld.dms.agent.store;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 外部 Agent OAuth 客户端实体（agt_oauth_client，tenant_id 为 NULL 表示全局客户端）。
 */
@TableName("agt_oauth_client")
public class OAuthClientEntity extends BaseEntity {

    private Long tenantId;
    private String clientId;
    private String clientName;
    private String redirectUrisJson;
    private String allowedScopesJson;
    private Boolean dcrRegistered;
    private String status;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getClientName() {
        return clientName;
    }

    public void setClientName(String clientName) {
        this.clientName = clientName;
    }

    public String getRedirectUrisJson() {
        return redirectUrisJson;
    }

    public void setRedirectUrisJson(String redirectUrisJson) {
        this.redirectUrisJson = redirectUrisJson;
    }

    public String getAllowedScopesJson() {
        return allowedScopesJson;
    }

    public void setAllowedScopesJson(String allowedScopesJson) {
        this.allowedScopesJson = allowedScopesJson;
    }

    public Boolean getDcrRegistered() {
        return dcrRegistered;
    }

    public void setDcrRegistered(Boolean dcrRegistered) {
        this.dcrRegistered = dcrRegistered;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
