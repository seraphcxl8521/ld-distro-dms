package com.ld.dms.order.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import org.springframework.stereotype.Service;

/**
 * 订单查询对外 Facade：按租户与渠道校验外部订单号是否存在。
 */
@Service
public class OrderQueryFacadeImpl implements OrderQueryFacade {

    private final DistributionOrderMapper distributionOrderMapper;

    public OrderQueryFacadeImpl(DistributionOrderMapper distributionOrderMapper) {
        this.distributionOrderMapper = distributionOrderMapper;
    }

    @Override
    public boolean existsByExternalOrderNo(long tenantId, String channelCode, String externalOrderNo) {
        if (tenantId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "tenantId 必须大于 0");
        }
        if (channelCode == null || channelCode.isBlank() || externalOrderNo == null || externalOrderNo.isBlank()) {
            return false;
        }
        return TenantContext.runInTenant(tenantId, () -> {
            Long count = distributionOrderMapper.selectCount(new QueryWrapper<DistributionOrderEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("channel_code", channelCode)
                    .eq("external_order_no", externalOrderNo));
            return count != null && count > 0;
        });
    }
}
