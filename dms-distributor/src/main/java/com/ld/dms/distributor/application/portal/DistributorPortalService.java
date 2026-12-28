package com.ld.dms.distributor.application.portal;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.domain.UpgradeRule;
import com.ld.dms.distributor.domain.UpgradeRuleCodec;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 分销商移动端门户服务：个人资料、直推下级列表与等级晋升进度查询。
 * 仅 ACTIVE 分销商可访问；手机号只返回脱敏值。
 */
@Service
public class DistributorPortalService {

    private final DistributorMapper distributorMapper;
    private final TierMapper tierMapper;

    public DistributorPortalService(DistributorMapper distributorMapper, TierMapper tierMapper) {
        this.distributorMapper = distributorMapper;
        this.tierMapper = tierMapper;
    }

    public DistributorProfileView getProfile(long distributorId) {
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireActiveDistributor(tenantId, distributorId);
        return new DistributorProfileView(
                entity.getId(),
                entity.getDistributorNo(),
                entity.getInviteCode(),
                entity.getMobileMasked(),
                entity.getNickname(),
                entity.getStatus(),
                entity.getTierId(),
                intValue(entity.getTierLevel()),
                longValue(entity.getSettledSalesAmount()),
                intValue(entity.getSettledOrderCount()),
                intValue(entity.getDirectActiveCount()));
    }

    public PageResult<DirectSubordinateView> listDirectSubordinates(long distributorId, PageQuery pageQuery) {
        long tenantId = TenantContext.requireTenantId();
        requireActiveDistributor(tenantId, distributorId);
        PageQuery page = (pageQuery == null ? PageQuery.of(null, null) : pageQuery).validate();

        QueryWrapper<DistributorEntity> wrapper = new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("parent_id", distributorId)
                .isNull("deleted_at")
                .ne("status", DistributorStatus.TERMINATED);
        Long total = distributorMapper.selectCount(wrapper);
        long totalCount = total == null ? 0L : total;
        if (totalCount == 0) {
            return new PageResult<>(List.of(), 0L, page.pageNo(), page.pageSize());
        }
        QueryWrapper<DistributorEntity> pageWrapper = wrapper.clone()
                .orderByDesc("created_at")
                .orderByDesc("id");
        // pageSize/offset 来自已校验的整型 PageQuery，LIMIT 数值无注入面
        pageWrapper.last("LIMIT " + page.offset() + ", " + page.pageSize());
        List<DistributorEntity> rows = distributorMapper.selectList(pageWrapper);
        List<DirectSubordinateView> items = rows == null ? List.of()
                : rows.stream().map(DistributorPortalService::toSubordinateView).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public DistributorUpgradeProgressView getUpgradeProgress(long distributorId) {
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireActiveDistributor(tenantId, distributorId);
        long salesAmount = longValue(entity.getSettledSalesAmount());
        int orderCount = intValue(entity.getSettledOrderCount());
        int directActiveCount = intValue(entity.getDirectActiveCount());
        int currentLevel = intValue(entity.getTierLevel());
        String currentTierName = entity.getTierId() == null ? null : findTierName(tenantId, entity.getTierId());

        TierEntity nextTier = tierMapper.selectOne(new QueryWrapper<TierEntity>()
                .eq("tenant_id", tenantId)
                .isNull("deleted_at")
                .gt("tier_level", currentLevel)
                .orderByAsc("tier_level")
                .orderByAsc("id")
                .last("LIMIT 1"));
        if (nextTier == null) {
            return new DistributorUpgradeProgressView(entity.getTierId(), currentLevel, currentTierName,
                    salesAmount, orderCount, directActiveCount,
                    null, null, null, null, null, null, null, null, null);
        }
        UpgradeRule rule = UpgradeRuleCodec.deserialize(nextTier.getUpgradeRuleJson());
        Long requiredSales = positiveOrNull(rule.minSettledSalesAmount());
        Integer requiredOrders = positiveOrNull(rule.minSettledOrderCount());
        Integer requiredActive = positiveOrNull(rule.minDirectActiveCount());
        return new DistributorUpgradeProgressView(
                entity.getTierId(), currentLevel, currentTierName,
                salesAmount, orderCount, directActiveCount,
                nextTier.getId(), nextTier.getTierName(), nextTier.getTierLevel(),
                requiredSales, requiredOrders, requiredActive,
                requiredSales == null ? null : Math.max(0L, requiredSales - salesAmount),
                requiredOrders == null ? null : Math.max(0, requiredOrders - orderCount),
                requiredActive == null ? null : Math.max(0, requiredActive - directActiveCount));
    }

    private DistributorEntity requireActiveDistributor(long tenantId, long distributorId) {
        DistributorEntity entity = distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at"));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
        }
        if (entity.getStatus() != DistributorStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        }
        return entity;
    }

    private String findTierName(long tenantId, long tierId) {
        TierEntity tier = tierMapper.selectOne(new QueryWrapper<TierEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", tierId)
                .isNull("deleted_at"));
        return tier == null ? null : tier.getTierName();
    }

    private static DirectSubordinateView toSubordinateView(DistributorEntity entity) {
        return new DirectSubordinateView(
                entity.getId(),
                entity.getDistributorNo(),
                entity.getNickname(),
                entity.getMobileMasked(),
                entity.getStatus(),
                entity.getTierId(),
                intValue(entity.getTierLevel()),
                entity.getCreatedAt());
    }

    private static Long positiveOrNull(Long value) {
        return value != null && value > 0 ? value : null;
    }

    private static Integer positiveOrNull(Integer value) {
        return value != null && value > 0 ? value : null;
    }

    private static long longValue(Long value) {
        return value == null ? 0L : value;
    }

    private static int intValue(Integer value) {
        return value == null ? 0 : value;
    }
}
