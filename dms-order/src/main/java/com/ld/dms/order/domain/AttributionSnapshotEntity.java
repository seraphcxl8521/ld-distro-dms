package com.ld.dms.order.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 下单时刻归因快照实体（ord_attribution_snapshot，与订单 1:1，不可变，不设软删除）。
 */
@TableName("ord_attribution_snapshot")
public class AttributionSnapshotEntity extends BaseEntity {

    private Long tenantId;
    private Long orderId;
    private Long directDistributorId;
    private Boolean selfPurchaseEnabled;
    private String ruleVersion;
    private String chainJson;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getDirectDistributorId() {
        return directDistributorId;
    }

    public void setDirectDistributorId(Long directDistributorId) {
        this.directDistributorId = directDistributorId;
    }

    public Boolean getSelfPurchaseEnabled() {
        return selfPurchaseEnabled;
    }

    public void setSelfPurchaseEnabled(Boolean selfPurchaseEnabled) {
        this.selfPurchaseEnabled = selfPurchaseEnabled;
    }

    public String getRuleVersion() {
        return ruleVersion;
    }

    public void setRuleVersion(String ruleVersion) {
        this.ruleVersion = ruleVersion;
    }

    public String getChainJson() {
        return chainJson;
    }

    public void setChainJson(String chainJson) {
        this.chainJson = chainJson;
    }
}
