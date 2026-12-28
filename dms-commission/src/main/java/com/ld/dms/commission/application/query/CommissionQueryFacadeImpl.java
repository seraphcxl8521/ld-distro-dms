package com.ld.dms.commission.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.commission.api.CommissionQueryFacade;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import org.springframework.stereotype.Service;

/**
 * 分润查询对外 Facade：按幂等唯一键查询单条分润明细状态。
 */
@Service
public class CommissionQueryFacadeImpl implements CommissionQueryFacade {

    private final CommissionRecordMapper commissionRecordMapper;

    public CommissionQueryFacadeImpl(CommissionRecordMapper commissionRecordMapper) {
        this.commissionRecordMapper = commissionRecordMapper;
    }

    @Override
    public CommissionStatus statusOf(long tenantId, long orderItemId,
                                     long beneficiaryDistributorId, String commissionType) {
        if (tenantId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "tenantId 必须大于 0");
        }
        if (commissionType == null || commissionType.isBlank()) {
            return null;
        }
        return TenantContext.runInTenant(tenantId, () -> {
            CommissionRecordEntity record = commissionRecordMapper.selectOne(
                    new QueryWrapper<CommissionRecordEntity>()
                            .eq("tenant_id", tenantId)
                            .eq("order_item_id", orderItemId)
                            .eq("beneficiary_distributor_id", beneficiaryDistributorId)
                            .eq("commission_type", commissionType.trim()));
            return record == null ? null : record.getStatus();
        });
    }
}
