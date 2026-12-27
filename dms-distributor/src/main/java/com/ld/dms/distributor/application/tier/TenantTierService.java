package com.ld.dms.distributor.application.tier;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.domain.UpgradeRuleCodec;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 租户级分销商等级管理：编码/数值租户内唯一、晋升规则 JSON 校验、软删除保护（有在籍分销商禁止删除），
 * 等级数值变更时同步更新该等级下未软删分销商的冗余 tier_level。
 */
@Service
public class TenantTierService {

    private final TierMapper tierMapper;
    private final DistributorMapper distributorMapper;

    public TenantTierService(TierMapper tierMapper, DistributorMapper distributorMapper) {
        this.tierMapper = tierMapper;
        this.distributorMapper = distributorMapper;
    }

    public List<TierView> listTiers() {
        long tenantId = TenantContext.requireTenantId();
        List<TierEntity> tiers = tierMapper.selectList(new LambdaQueryWrapper<TierEntity>()
                .eq(TierEntity::getTenantId, tenantId)
                .isNull(TierEntity::getDeletedAt)
                .orderByAsc(TierEntity::getTierLevel));
        return tiers == null ? List.of() : tiers.stream().map(TenantTierService::toView).toList();
    }

    public TierView getTier(long tierId) {
        long tenantId = TenantContext.requireTenantId();
        return toView(requireTier(tenantId, tierId));
    }

    @Transactional
    public TierView createTier(CreateTierCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "创建等级命令不能为空");
        }
        validateFields(command.tierCode(), command.tierName(), command.tierLevel());
        long tenantId = TenantContext.requireTenantId();
        String tierCode = normalizeCode(command.tierCode());
        String upgradeRuleJson = canonicalizeRule(command.upgradeRule());
        checkUnique(tenantId, tierCode, command.tierLevel(), null);

        LocalDateTime now = LocalDateTime.now();
        TierEntity entity = new TierEntity();
        entity.setTenantId(tenantId);
        entity.setTierCode(tierCode);
        entity.setTierName(command.tierName().trim());
        entity.setTierLevel(command.tierLevel());
        entity.setUpgradeRuleJson(upgradeRuleJson);
        entity.setDeletedAt(null);
        entity.setDeleteToken(0L);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            tierMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.CONFLICT, "等级编码或等级数值已存在");
        }
        return toView(entity);
    }

    @Transactional
    public TierView updateTier(long tierId, UpdateTierCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "更新等级命令不能为空");
        }
        validateFields(command.tierCode(), command.tierName(), command.tierLevel());
        long tenantId = TenantContext.requireTenantId();
        TierEntity existing = requireTier(tenantId, tierId);
        String tierCode = normalizeCode(command.tierCode());
        String upgradeRuleJson = canonicalizeRule(command.upgradeRule());
        checkUnique(tenantId, tierCode, command.tierLevel(), tierId);

        LocalDateTime now = LocalDateTime.now();
        TierEntity update = new TierEntity();
        update.setTierCode(tierCode);
        update.setTierName(command.tierName().trim());
        update.setTierLevel(command.tierLevel());
        update.setUpgradeRuleJson(upgradeRuleJson);
        update.setUpdatedAt(now);
        try {
            tierMapper.update(update, new LambdaUpdateWrapper<TierEntity>()
                    .eq(TierEntity::getTenantId, tenantId)
                    .eq(TierEntity::getId, tierId)
                    .isNull(TierEntity::getDeletedAt));
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.CONFLICT, "等级编码或等级数值已存在");
        }
        if (!Objects.equals(existing.getTierLevel(), command.tierLevel())) {
            distributorMapper.update(null, new LambdaUpdateWrapper<DistributorEntity>()
                    .eq(DistributorEntity::getTenantId, tenantId)
                    .eq(DistributorEntity::getTierId, tierId)
                    .isNull(DistributorEntity::getDeletedAt)
                    .set(DistributorEntity::getTierLevel, command.tierLevel()));
        }
        return new TierView(tierId, tierCode, command.tierName().trim(), command.tierLevel(),
                UpgradeRuleCodec.deserialize(upgradeRuleJson), existing.getCreatedAt(), now);
    }

    @Transactional
    public void deleteTier(long tierId) {
        long tenantId = TenantContext.requireTenantId();
        requireTier(tenantId, tierId);
        Long boundCount = distributorMapper.selectCount(new LambdaQueryWrapper<DistributorEntity>()
                .eq(DistributorEntity::getTenantId, tenantId)
                .eq(DistributorEntity::getTierId, tierId)
                .isNull(DistributorEntity::getDeletedAt));
        if (boundCount != null && boundCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该等级下仍存在分销商，禁止删除");
        }
        tierMapper.update(null, new LambdaUpdateWrapper<TierEntity>()
                .eq(TierEntity::getTenantId, tenantId)
                .eq(TierEntity::getId, tierId)
                .isNull(TierEntity::getDeletedAt)
                .set(TierEntity::getDeletedAt, LocalDateTime.now())
                .set(TierEntity::getDeleteToken, tierId));
    }

    private TierEntity requireTier(long tenantId, long tierId) {
        TierEntity tier = tierMapper.selectOne(new LambdaQueryWrapper<TierEntity>()
                .eq(TierEntity::getTenantId, tenantId)
                .eq(TierEntity::getId, tierId)
                .isNull(TierEntity::getDeletedAt));
        if (tier == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "等级不存在");
        }
        return tier;
    }

    private void checkUnique(long tenantId, String tierCode, int tierLevel, Long excludeId) {
        LambdaQueryWrapper<TierEntity> codeQuery = new LambdaQueryWrapper<TierEntity>()
                .eq(TierEntity::getTenantId, tenantId)
                .eq(TierEntity::getTierCode, tierCode)
                .isNull(TierEntity::getDeletedAt);
        LambdaQueryWrapper<TierEntity> levelQuery = new LambdaQueryWrapper<TierEntity>()
                .eq(TierEntity::getTenantId, tenantId)
                .eq(TierEntity::getTierLevel, tierLevel)
                .isNull(TierEntity::getDeletedAt);
        if (excludeId != null) {
            codeQuery.ne(TierEntity::getId, excludeId);
            levelQuery.ne(TierEntity::getId, excludeId);
        }
        Long codeCount = tierMapper.selectCount(codeQuery);
        if (codeCount != null && codeCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "等级编码已存在");
        }
        Long levelCount = tierMapper.selectCount(levelQuery);
        if (levelCount != null && levelCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "等级数值已存在");
        }
    }

    private static void validateFields(String tierCode, String tierName, Integer tierLevel) {
        if (tierCode == null || tierCode.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "等级编码不能为空");
        }
        if (tierName == null || tierName.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "等级名称不能为空");
        }
        if (tierLevel == null || tierLevel < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "等级数值必须大于等于 1");
        }
    }

    private static String normalizeCode(String tierCode) {
        return tierCode.trim().toUpperCase(Locale.ROOT);
    }

    private static String canonicalizeRule(String upgradeRule) {
        return UpgradeRuleCodec.serialize(UpgradeRuleCodec.deserialize(upgradeRule));
    }

    private static TierView toView(TierEntity entity) {
        return new TierView(entity.getId(), entity.getTierCode(), entity.getTierName(), entity.getTierLevel(),
                UpgradeRuleCodec.deserialize(entity.getUpgradeRuleJson()), entity.getCreatedAt(), entity.getUpdatedAt());
    }
}
