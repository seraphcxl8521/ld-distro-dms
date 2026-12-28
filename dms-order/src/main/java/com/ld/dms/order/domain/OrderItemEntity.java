package com.ld.dms.order.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ld.dms.common.entity.BaseEntity;

/**
 * 分销订单行 SKU 明细实体（ord_order_item，不可变单据，不设软删除）。
 */
@TableName("ord_order_item")
public class OrderItemEntity extends BaseEntity {

    private Long tenantId;
    private Long orderId;
    private String externalItemId;
    private String externalSkuId;
    private String externalCategoryId;
    private String skuName;
    private Integer quantity;
    private Long paidAmount;
    private Long commissionableAmount;
    private Integer refundedQuantity;
    private Long refundedAmount;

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

    public String getExternalItemId() {
        return externalItemId;
    }

    public void setExternalItemId(String externalItemId) {
        this.externalItemId = externalItemId;
    }

    public String getExternalSkuId() {
        return externalSkuId;
    }

    public void setExternalSkuId(String externalSkuId) {
        this.externalSkuId = externalSkuId;
    }

    public String getExternalCategoryId() {
        return externalCategoryId;
    }

    public void setExternalCategoryId(String externalCategoryId) {
        this.externalCategoryId = externalCategoryId;
    }

    public String getSkuName() {
        return skuName;
    }

    public void setSkuName(String skuName) {
        this.skuName = skuName;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public Long getPaidAmount() {
        return paidAmount;
    }

    public void setPaidAmount(Long paidAmount) {
        this.paidAmount = paidAmount;
    }

    public Long getCommissionableAmount() {
        return commissionableAmount;
    }

    public void setCommissionableAmount(Long commissionableAmount) {
        this.commissionableAmount = commissionableAmount;
    }

    public Integer getRefundedQuantity() {
        return refundedQuantity;
    }

    public void setRefundedQuantity(Integer refundedQuantity) {
        this.refundedQuantity = refundedQuantity;
    }

    public Long getRefundedAmount() {
        return refundedAmount;
    }

    public void setRefundedAmount(Long refundedAmount) {
        this.refundedAmount = refundedAmount;
    }
}
