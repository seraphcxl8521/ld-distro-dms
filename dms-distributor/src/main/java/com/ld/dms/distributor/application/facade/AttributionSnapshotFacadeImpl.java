package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.AttributionSnapshotFacade;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 归因快照 Facade：返回直推本人及其全部祖先的完整链（不按分佣深度截断），冻结祖先保留拓扑位置并透出状态。
 */
@Service
public class AttributionSnapshotFacadeImpl implements AttributionSnapshotFacade {

    private final DistributorMapper distributorMapper;

    public AttributionSnapshotFacadeImpl(DistributorMapper distributorMapper) {
        this.distributorMapper = distributorMapper;
    }

    @Override
    public List<AttributionNode> snapshotChain(long tenantId, long directDistributorId) {
        return TenantContext.runInTenant(tenantId, () -> {
            DistributorEntity direct = findActiveRecord(tenantId, directDistributorId);
            if (direct == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
            }
            if (direct.getStatus() != DistributorStatus.ACTIVE) {
                throw new BusinessException(ErrorCode.DISTRIBUTOR_NOT_ACTIVE, "直推分销商当前状态不可参与归因");
            }
            List<AttributionNode> chain = new ArrayList<>();
            chain.add(toNode(direct, 0));

            List<Long> ancestorIds = parseAncestorIds(direct.getAncestorPath());
            if (ancestorIds.isEmpty()) {
                return chain;
            }
            List<DistributorEntity> ancestors = distributorMapper.selectList(new LambdaQueryWrapper<DistributorEntity>()
                    .eq(DistributorEntity::getTenantId, tenantId)
                    .in(DistributorEntity::getId, ancestorIds)
                    .isNull(DistributorEntity::getDeletedAt));
            Map<Long, DistributorEntity> byId = new HashMap<>();
            if (ancestors != null) {
                for (DistributorEntity ancestor : ancestors) {
                    byId.put(ancestor.getId(), ancestor);
                }
            }
            int level = 1;
            for (int i = ancestorIds.size() - 1; i >= 0; i--) {
                DistributorEntity ancestor = byId.get(ancestorIds.get(i));
                if (ancestor == null) {
                    continue;
                }
                chain.add(toNode(ancestor, level++));
            }
            return chain;
        });
    }

    private DistributorEntity findActiveRecord(long tenantId, long distributorId) {
        return distributorMapper.selectOne(new LambdaQueryWrapper<DistributorEntity>()
                .eq(DistributorEntity::getTenantId, tenantId)
                .eq(DistributorEntity::getId, distributorId)
                .isNull(DistributorEntity::getDeletedAt));
    }

    /**
     * 解析 "/0/101/205/" 为不含根 0 的祖先 ID 列表，顺序为从根到父（由远到近）。
     */
    static List<Long> parseAncestorIds(String ancestorPath) {
        List<Long> ids = new ArrayList<>();
        if (ancestorPath == null || ancestorPath.isBlank()) {
            return ids;
        }
        for (String part : ancestorPath.split("/")) {
            if (part.isBlank()) {
                continue;
            }
            long id = Long.parseLong(part.trim());
            if (id != 0L) {
                ids.add(id);
            }
        }
        return ids;
    }

    private static AttributionNode toNode(DistributorEntity entity, int level) {
        return new AttributionNode(
                entity.getId(),
                level,
                entity.getTierId(),
                entity.getTierLevel() == null ? 0 : entity.getTierLevel(),
                entity.getStatus());
    }
}
