package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.distributor.application.tree.DistributorTreeService;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.ReparentLogEntity;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.ReparentLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierChangeLogMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分销商只读查询 Facade 实现：显式绑定租户上下文，分页强制上限 50，输出仅含脱敏手机号。
 */
@Service
public class DistributorReadFacadeImpl implements DistributorReadFacade {

    private static final int DEFAULT_PAGE_NO = 1;
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final DistributorMapper distributorMapper;
    private final TierChangeLogMapper tierChangeLogMapper;
    private final ReparentLogMapper reparentLogMapper;
    private final DistributorTreeService distributorTreeService;

    public DistributorReadFacadeImpl(DistributorMapper distributorMapper,
                                     TierChangeLogMapper tierChangeLogMapper,
                                     ReparentLogMapper reparentLogMapper,
                                     DistributorTreeService distributorTreeService) {
        this.distributorMapper = distributorMapper;
        this.tierChangeLogMapper = tierChangeLogMapper;
        this.reparentLogMapper = reparentLogMapper;
        this.distributorTreeService = distributorTreeService;
    }

    @Override
    public PageResult<DistributorSummary> searchDistributors(long tenantId, DistributorSearchQuery query) {
        requireTenant(tenantId);
        DistributorSearchQuery q = query == null
                ? new DistributorSearchQuery(null, null, null, null, null) : query;
        int pageNo = q.pageNo() == null ? DEFAULT_PAGE_NO : q.pageNo();
        int pageSize = q.pageSize() == null ? DEFAULT_PAGE_SIZE : q.pageSize();
        validatePage(pageNo, pageSize);
        return TenantContext.runInTenant(tenantId, () -> {
            QueryWrapper<DistributorEntity> wrapper = new QueryWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .isNull("deleted_at")
                    .eq(q.status() != null, "status", q.status())
                    .eq(q.tierId() != null, "tier_id", q.tierId());
            if (q.keyword() != null && !q.keyword().isBlank()) {
                String keyword = q.keyword().trim();
                wrapper.and(w -> w.like("nickname", keyword).or().like("distributor_no", keyword));
            }
            wrapper.orderByDesc("created_at").orderByDesc("id");
            Long total = distributorMapper.selectCount(wrapper);
            long totalCount = total == null ? 0L : total;
            if (totalCount == 0) {
                return new PageResult<>(List.of(), 0L, pageNo, pageSize);
            }
            QueryWrapper<DistributorEntity> pageWrapper = wrapper.clone();
            Page<DistributorEntity> pageResult = distributorMapper.selectPage(
                    new Page<>(pageNo, pageSize, false), pageWrapper);
            List<DistributorEntity> rows = pageResult == null ? null : pageResult.getRecords();
            List<DistributorSummary> items = rows == null ? List.of()
                    : rows.stream().map(DistributorReadFacadeImpl::toSummary).toList();
            return new PageResult<>(items, totalCount, pageNo, pageSize);
        });
    }

    @Override
    public DistributorDetail getDistributorDetail(long tenantId, long distributorId) {
        requireTenant(tenantId);
        return TenantContext.runInTenant(tenantId, () -> toDetail(requireDistributor(tenantId, distributorId)));
    }

    @Override
    public List<TierChangeLog> listTierChangeLogs(long tenantId, long distributorId) {
        requireTenant(tenantId);
        return TenantContext.runInTenant(tenantId, () -> {
            List<TierChangeLogEntity> logs = tierChangeLogMapper.selectList(new QueryWrapper<TierChangeLogEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("distributor_id", distributorId)
                    .orderByDesc("created_at")
                    .orderByDesc("id"));
            return logs == null ? List.of() : logs.stream()
                    .map(entity -> new TierChangeLog(
                            entity.getId(),
                            entity.getDistributorId() == null ? 0L : entity.getDistributorId(),
                            entity.getOldTierId(),
                            entity.getNewTierId(),
                            entity.getChangeType(),
                            entity.getTriggerOrderId(),
                            entity.getReason(),
                            entity.getOperatorId(),
                            entity.getCreatedAt()))
                    .toList();
        });
    }

    @Override
    public List<ReparentLog> listReparentLogs(long tenantId, long distributorId) {
        requireTenant(tenantId);
        return TenantContext.runInTenant(tenantId, () -> {
            List<ReparentLogEntity> logs = reparentLogMapper.selectList(new QueryWrapper<ReparentLogEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("distributor_id", distributorId)
                    .orderByDesc("created_at")
                    .orderByDesc("id"));
            return logs == null ? List.of() : logs.stream()
                    .map(entity -> new ReparentLog(
                            entity.getId(),
                            entity.getDistributorId() == null ? 0L : entity.getDistributorId(),
                            entity.getOldParentId(),
                            entity.getNewParentId(),
                            entity.getOldAncestorPath(),
                            entity.getNewAncestorPath(),
                            entity.getAffectedSubtreeCount(),
                            entity.getReason(),
                            entity.getOperatorId(),
                            entity.getCreatedAt()))
                    .toList();
        });
    }

    @Override
    public DistributorTree getDistributorTree(long tenantId, long distributorId, Integer maxRelativeDepth) {
        requireTenant(tenantId);
        if (maxRelativeDepth != null && maxRelativeDepth < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "maxRelativeDepth 不能为负数");
        }
        return TenantContext.runInTenant(tenantId, () -> {
            DistributorEntity root = requireDistributor(tenantId, distributorId);
            List<AttributionNode> chain = buildAttributionChain(tenantId, root);
            List<SubtreeNode> subtree = distributorTreeService.listSubtree(distributorId, maxRelativeDepth).stream()
                    .map(node -> new SubtreeNode(
                            node.id(),
                            node.distributorNo(),
                            node.nickname(),
                            node.mobileMasked(),
                            node.parentId(),
                            node.depth(),
                            node.tierId(),
                            node.tierLevel(),
                            node.status(),
                            node.directActiveCount()))
                    .toList();
            return new DistributorTree(chain, subtree);
        });
    }

    @Override
    public long countPendingDistributors(long tenantId) {
        requireTenant(tenantId);
        return TenantContext.runInTenant(tenantId, () -> {
            Long count = distributorMapper.selectCount(new QueryWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("status", DistributorStatus.PENDING)
                    .isNull("deleted_at"));
            return count == null ? 0L : count;
        });
    }

    private List<AttributionNode> buildAttributionChain(long tenantId, DistributorEntity root) {
        List<AttributionNode> chain = new ArrayList<>();
        chain.add(toAttributionNode(root, 0));
        List<Long> ancestorIds = AttributionSnapshotFacadeImpl.parseAncestorIds(root.getAncestorPath());
        if (ancestorIds.isEmpty()) {
            return chain;
        }
        List<DistributorEntity> ancestors = distributorMapper.selectList(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .in("id", ancestorIds)
                .isNull("deleted_at"));
        Map<Long, DistributorEntity> byId = new HashMap<>();
        if (ancestors != null) {
            for (DistributorEntity ancestor : ancestors) {
                byId.put(ancestor.getId(), ancestor);
            }
        }
        int level = 1;
        for (int i = ancestorIds.size() - 1; i >= 0; i--) {
            DistributorEntity ancestor = byId.get(ancestorIds.get(i));
            if (ancestor != null) {
                chain.add(toAttributionNode(ancestor, level++));
            }
        }
        return chain;
    }

    private DistributorEntity requireDistributor(long tenantId, long distributorId) {
        DistributorEntity entity = distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at"));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
        }
        return entity;
    }

    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "tenantId 必须大于 0");
        }
    }

    private static void validatePage(int pageNo, int pageSize) {
        if (pageNo < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageSize 必须在 1 到 50 之间");
        }
    }

    private static DistributorSummary toSummary(DistributorEntity entity) {
        return new DistributorSummary(
                entity.getId(),
                entity.getDistributorNo(),
                entity.getInviteCode(),
                entity.getMobileMasked(),
                entity.getNickname(),
                entity.getParentId(),
                entity.getDepth(),
                entity.getTierId(),
                entity.getTierLevel(),
                entity.getStatus(),
                entity.getDirectActiveCount(),
                entity.getCreatedAt());
    }

    private static DistributorDetail toDetail(DistributorEntity entity) {
        return new DistributorDetail(
                entity.getId(),
                entity.getDistributorNo(),
                entity.getInviteCode(),
                entity.getMobileMasked(),
                entity.getNickname(),
                entity.getParentId(),
                entity.getAncestorPath(),
                entity.getDepth(),
                entity.getTierId(),
                entity.getTierLevel(),
                entity.getStatus(),
                entity.getSettledSalesAmount(),
                entity.getSettledOrderCount(),
                entity.getDirectActiveCount(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static AttributionNode toAttributionNode(DistributorEntity entity, int level) {
        return new AttributionNode(
                entity.getId(),
                level,
                entity.getDistributorNo(),
                entity.getNickname(),
                entity.getMobileMasked(),
                entity.getTierId(),
                entity.getTierLevel() == null ? 0 : entity.getTierLevel(),
                entity.getStatus());
    }
}
