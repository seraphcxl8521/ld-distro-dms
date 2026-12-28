package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 分销商状态查询 Facade：同步跨模块调用时通过 TenantContext.runInTenant 绑定租户上下文。
 */
@Service
public class DistributorStatusFacadeImpl implements DistributorStatusFacade {

    private final DistributorMapper distributorMapper;

    public DistributorStatusFacadeImpl(DistributorMapper distributorMapper) {
        this.distributorMapper = distributorMapper;
    }

    @Override
    public boolean isActive(long tenantId, long distributorId) {
        return findStatus(tenantId, distributorId).map(status -> status == DistributorStatus.ACTIVE).orElse(false);
    }

    @Override
    public Optional<DistributorStatus> findStatus(long tenantId, long distributorId) {
        return TenantContext.runInTenant(tenantId, () -> {
            DistributorEntity entity = distributorMapper.selectOne(new LambdaQueryWrapper<DistributorEntity>()
                    .eq(DistributorEntity::getTenantId, tenantId)
                    .eq(DistributorEntity::getId, distributorId)
                    .isNull(DistributorEntity::getDeletedAt));
            return Optional.ofNullable(entity).map(DistributorEntity::getStatus);
        });
    }
}
