package com.ld.dms.commission.application.rule;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionDomainException;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.CommissionRuleValidator;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.ItemOverrideSpec;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.commission.domain.TenantCommissionPolicy;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleOverrideEntity;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 分润规则与 SKU/类目覆盖命令服务：写时校验租户最大深度与总费率封顶，维护唯一默认规则与软删除保护，
 * 写事务提交后回调缓存失效。
 */
@Service
public class CommissionRuleCommandService {

    private static final Logger log = LoggerFactory.getLogger(CommissionRuleCommandService.class);

    private final CommissionRuleMapper ruleMapper;
    private final CommissionRuleOverrideMapper overrideMapper;
    private final RuleConfigCodec codec;
    private final CommissionProperties properties;
    private final TenantQueryFacade tenantQueryFacade;
    private final ObjectProvider<ActiveRuleCacheInvalidator> cacheInvalidatorProvider;
    private final CommissionRuleValidator ruleValidator = new CommissionRuleValidator();

    public CommissionRuleCommandService(CommissionRuleMapper ruleMapper,
                                        CommissionRuleOverrideMapper overrideMapper,
                                        RuleConfigCodec codec,
                                        CommissionProperties properties,
                                        TenantQueryFacade tenantQueryFacade,
                                        ObjectProvider<ActiveRuleCacheInvalidator> cacheInvalidatorProvider) {
        this.ruleMapper = ruleMapper;
        this.overrideMapper = overrideMapper;
        this.codec = codec;
        this.properties = properties;
        this.tenantQueryFacade = tenantQueryFacade;
        this.cacheInvalidatorProvider = cacheInvalidatorProvider;
    }

    @Transactional
    public CommissionRuleDetailView createRule(CreateRuleCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "创建规则命令不能为空");
        }
        if (command.ruleName() == null || command.ruleName().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "规则名称不能为空");
        }
        if (command.strategyType() == null) {
            throw invalid("strategyType 不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        TenantSettingSnapshot setting = tenantQueryFacade.getTenantSetting(tenantId);
        RuleConfigPayload payload = normalizeMainPayload(command.strategyType(), command.ruleConfig());
        String configJson = codec.serialize(payload);
        validateMainRule(0L, command.strategyType(), configJson, setting);

        RuleStatus status = command.status() == null ? RuleStatus.INACTIVE : command.status();
        boolean isDefault = command.isDefault() && status == RuleStatus.ACTIVE;
        if (isDefault) {
            clearOtherDefaults(tenantId, null);
        }

        LocalDateTime now = LocalDateTime.now();
        CommissionRuleEntity entity = new CommissionRuleEntity();
        entity.setTenantId(tenantId);
        entity.setRuleName(command.ruleName().trim());
        entity.setVersion(1);
        entity.setStrategyType(command.strategyType());
        entity.setRuleConfigJson(configJson);
        entity.setIsDefault(isDefault);
        entity.setStatus(status);
        entity.setDeletedAt(null);
        entity.setDeleteToken(0L);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        ruleMapper.insert(entity);
        evictAfterCommit(tenantId);
        return toDetail(entity, List.of());
    }

    @Transactional
    public CommissionRuleDetailView updateRule(long ruleId, UpdateRuleCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "更新规则命令不能为空");
        }
        if (command.ruleName() == null || command.ruleName().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "规则名称不能为空");
        }
        if (command.strategyType() == null) {
            throw invalid("strategyType 不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity existing = requireRule(tenantId, ruleId);
        TenantSettingSnapshot setting = tenantQueryFacade.getTenantSetting(tenantId);
        RuleConfigPayload payload = normalizeMainPayload(command.strategyType(), command.ruleConfig());
        String configJson = codec.serialize(payload);
        validateMainRule(ruleId, command.strategyType(), configJson, setting);

        int nextVersion = existing.getVersion() + 1;
        LocalDateTime now = LocalDateTime.now();
        ruleMapper.update(null, new LambdaUpdateWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .eq(CommissionRuleEntity::getId, ruleId)
                .isNull(CommissionRuleEntity::getDeletedAt)
                .set(CommissionRuleEntity::getRuleName, command.ruleName().trim())
                .set(CommissionRuleEntity::getStrategyType, command.strategyType())
                .set(CommissionRuleEntity::getRuleConfigJson, configJson)
                .set(CommissionRuleEntity::getVersion, nextVersion)
                .set(CommissionRuleEntity::getUpdatedAt, now));
        evictAfterCommit(tenantId);

        existing.setRuleName(command.ruleName().trim());
        existing.setStrategyType(command.strategyType());
        existing.setRuleConfigJson(configJson);
        existing.setVersion(nextVersion);
        existing.setUpdatedAt(now);
        return toDetail(existing, listOverridesInternal(tenantId, ruleId));
    }

    @Transactional
    public CommissionRuleDetailView activateRule(long ruleId, boolean setDefault) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity existing = requireRule(tenantId, ruleId);
        TenantSettingSnapshot setting = tenantQueryFacade.getTenantSetting(tenantId);
        validateMainRule(ruleId, existing.getStrategyType(), existing.getRuleConfigJson(), setting);

        if (setDefault) {
            clearOtherDefaults(tenantId, ruleId);
        }
        LocalDateTime now = LocalDateTime.now();
        LambdaUpdateWrapper<CommissionRuleEntity> update = new LambdaUpdateWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .eq(CommissionRuleEntity::getId, ruleId)
                .isNull(CommissionRuleEntity::getDeletedAt)
                .set(CommissionRuleEntity::getStatus, RuleStatus.ACTIVE)
                .set(CommissionRuleEntity::getUpdatedAt, now);
        if (setDefault) {
            update.set(CommissionRuleEntity::getIsDefault, true);
        }
        ruleMapper.update(null, update);
        evictAfterCommit(tenantId);

        existing.setStatus(RuleStatus.ACTIVE);
        if (setDefault) {
            existing.setIsDefault(true);
        }
        existing.setUpdatedAt(now);
        return toDetail(existing, listOverridesInternal(tenantId, ruleId));
    }

    @Transactional
    public CommissionRuleDetailView deactivateRule(long ruleId) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity existing = requireRule(tenantId, ruleId);
        LocalDateTime now = LocalDateTime.now();
        ruleMapper.update(null, new LambdaUpdateWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .eq(CommissionRuleEntity::getId, ruleId)
                .isNull(CommissionRuleEntity::getDeletedAt)
                .set(CommissionRuleEntity::getStatus, RuleStatus.INACTIVE)
                .set(CommissionRuleEntity::getIsDefault, false)
                .set(CommissionRuleEntity::getUpdatedAt, now));
        evictAfterCommit(tenantId);

        existing.setStatus(RuleStatus.INACTIVE);
        existing.setIsDefault(false);
        existing.setUpdatedAt(now);
        return toDetail(existing, listOverridesInternal(tenantId, ruleId));
    }

    @Transactional
    public void deleteRule(long ruleId) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity existing = requireRule(tenantId, ruleId);
        if (existing.getStatus() == RuleStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN);
        }
        LocalDateTime now = LocalDateTime.now();
        ruleMapper.update(null, new LambdaUpdateWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .eq(CommissionRuleEntity::getId, ruleId)
                .isNull(CommissionRuleEntity::getDeletedAt)
                .set(CommissionRuleEntity::getDeletedAt, now)
                .set(CommissionRuleEntity::getDeleteToken, ruleId)
                .set(CommissionRuleEntity::getUpdatedAt, now));
        List<CommissionRuleOverrideEntity> overrides = overrideMapper.selectList(
                new LambdaQueryWrapper<CommissionRuleOverrideEntity>()
                        .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                        .eq(CommissionRuleOverrideEntity::getRuleId, ruleId)
                        .isNull(CommissionRuleOverrideEntity::getDeletedAt));
        if (overrides != null) {
            for (CommissionRuleOverrideEntity override : overrides) {
                overrideMapper.update(null, new LambdaUpdateWrapper<CommissionRuleOverrideEntity>()
                        .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                        .eq(CommissionRuleOverrideEntity::getId, override.getId())
                        .isNull(CommissionRuleOverrideEntity::getDeletedAt)
                        .set(CommissionRuleOverrideEntity::getDeletedAt, now)
                        .set(CommissionRuleOverrideEntity::getDeleteToken, override.getId())
                        .set(CommissionRuleOverrideEntity::getUpdatedAt, now));
            }
        }
        evictAfterCommit(tenantId);
    }

    @Transactional
    public CommissionRuleOverrideView createOverride(long ruleId, CreateOverrideCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "创建覆盖命令不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity rule = requireRule(tenantId, ruleId);
        OverrideScopeType scopeType = requireScopeType(command.scopeType());
        String targetId = requireTargetId(command.externalTargetId());
        checkOverrideDuplicate(tenantId, ruleId, scopeType, targetId, null);

        String configJson = command.participate()
                ? validateAndSerializeOverride(tenantId, rule, scopeType, targetId, command.overrideConfig())
                : null;
        LocalDateTime now = LocalDateTime.now();
        CommissionRuleOverrideEntity entity = new CommissionRuleOverrideEntity();
        entity.setTenantId(tenantId);
        entity.setRuleId(ruleId);
        entity.setScopeType(scopeType);
        entity.setExternalTargetId(targetId);
        entity.setParticipate(command.participate());
        entity.setOverrideConfigJson(configJson);
        entity.setDeletedAt(null);
        entity.setDeleteToken(0L);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            overrideMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw duplicateOverride();
        }
        evictAfterCommit(tenantId);
        return toOverrideView(entity);
    }

    @Transactional
    public CommissionRuleOverrideView updateOverride(long ruleId, long overrideId, UpdateOverrideCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "更新覆盖命令不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity rule = requireRule(tenantId, ruleId);
        CommissionRuleOverrideEntity existing = requireOverride(tenantId, ruleId, overrideId);
        OverrideScopeType scopeType = requireScopeType(command.scopeType());
        String targetId = requireTargetId(command.externalTargetId());
        checkOverrideDuplicate(tenantId, ruleId, scopeType, targetId, overrideId);

        String configJson = command.participate()
                ? validateAndSerializeOverride(tenantId, rule, scopeType, targetId, command.overrideConfig())
                : null;
        LocalDateTime now = LocalDateTime.now();
        try {
            overrideMapper.update(null, new LambdaUpdateWrapper<CommissionRuleOverrideEntity>()
                    .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                    .eq(CommissionRuleOverrideEntity::getId, overrideId)
                    .eq(CommissionRuleOverrideEntity::getRuleId, ruleId)
                    .isNull(CommissionRuleOverrideEntity::getDeletedAt)
                    .set(CommissionRuleOverrideEntity::getScopeType, scopeType)
                    .set(CommissionRuleOverrideEntity::getExternalTargetId, targetId)
                    .set(CommissionRuleOverrideEntity::getParticipate, command.participate())
                    .set(CommissionRuleOverrideEntity::getOverrideConfigJson, configJson)
                    .set(CommissionRuleOverrideEntity::getUpdatedAt, now));
        } catch (DuplicateKeyException e) {
            throw duplicateOverride();
        }
        evictAfterCommit(tenantId);

        existing.setScopeType(scopeType);
        existing.setExternalTargetId(targetId);
        existing.setParticipate(command.participate());
        existing.setOverrideConfigJson(configJson);
        existing.setUpdatedAt(now);
        return toOverrideView(existing);
    }

    @Transactional
    public void deleteOverride(long ruleId, long overrideId) {
        long tenantId = TenantContext.requireTenantId();
        requireRule(tenantId, ruleId);
        CommissionRuleOverrideEntity existing = requireOverride(tenantId, ruleId, overrideId);
        LocalDateTime now = LocalDateTime.now();
        overrideMapper.update(null, new LambdaUpdateWrapper<CommissionRuleOverrideEntity>()
                .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                .eq(CommissionRuleOverrideEntity::getId, overrideId)
                .eq(CommissionRuleOverrideEntity::getRuleId, ruleId)
                .isNull(CommissionRuleOverrideEntity::getDeletedAt)
                .set(CommissionRuleOverrideEntity::getDeletedAt, now)
                .set(CommissionRuleOverrideEntity::getDeleteToken, existing.getId())
                .set(CommissionRuleOverrideEntity::getUpdatedAt, now));
        evictAfterCommit(tenantId);
    }

    public CommissionRuleDetailView getRuleDetail(long ruleId) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity rule = requireRule(tenantId, ruleId);
        return toDetail(rule, listOverridesInternal(tenantId, ruleId));
    }

    public PageResult<CommissionRuleView> listRules(RuleStatus status, Integer pageNo, Integer pageSize) {
        long tenantId = TenantContext.requireTenantId();
        PageQuery page = PageQuery.of(pageNo, pageSize).validate();
        LambdaQueryWrapper<CommissionRuleEntity> wrapper = new LambdaQueryWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .isNull(CommissionRuleEntity::getDeletedAt)
                .eq(status != null, CommissionRuleEntity::getStatus, status)
                .orderByDesc(CommissionRuleEntity::getCreatedAt)
                .orderByDesc(CommissionRuleEntity::getId);
        Page<CommissionRuleEntity> pageResult = ruleMapper.selectPage(new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long total = pageResult == null ? 0L : pageResult.getTotal();
        List<CommissionRuleEntity> records = pageResult == null ? null : pageResult.getRecords();
        List<CommissionRuleView> items = records == null ? List.of()
                : records.stream().map(this::toRuleView).toList();
        return new PageResult<>(items, total, page.pageNo(), page.pageSize());
    }

    public List<CommissionRuleOverrideView> listOverrides(long ruleId) {
        long tenantId = TenantContext.requireTenantId();
        requireRule(tenantId, ruleId);
        return listOverridesInternal(tenantId, ruleId).stream()
                .map(this::toOverrideView)
                .toList();
    }

    private CommissionRuleEntity requireRule(long tenantId, long ruleId) {
        CommissionRuleEntity rule = ruleMapper.selectOne(new LambdaQueryWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .eq(CommissionRuleEntity::getId, ruleId)
                .isNull(CommissionRuleEntity::getDeletedAt));
        if (rule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分润规则不存在");
        }
        return rule;
    }

    private CommissionRuleOverrideEntity requireOverride(long tenantId, long ruleId, long overrideId) {
        CommissionRuleOverrideEntity override = overrideMapper.selectOne(
                new LambdaQueryWrapper<CommissionRuleOverrideEntity>()
                        .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                        .eq(CommissionRuleOverrideEntity::getRuleId, ruleId)
                        .eq(CommissionRuleOverrideEntity::getId, overrideId)
                        .isNull(CommissionRuleOverrideEntity::getDeletedAt));
        if (override == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "覆盖规则不存在");
        }
        return override;
    }

    private List<CommissionRuleOverrideEntity> listOverridesInternal(long tenantId, long ruleId) {
        List<CommissionRuleOverrideEntity> overrides = overrideMapper.selectList(
                new LambdaQueryWrapper<CommissionRuleOverrideEntity>()
                        .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                        .eq(CommissionRuleOverrideEntity::getRuleId, ruleId)
                        .isNull(CommissionRuleOverrideEntity::getDeletedAt)
                        .orderByAsc(CommissionRuleOverrideEntity::getId));
        return overrides == null ? List.of() : overrides;
    }

    private void checkOverrideDuplicate(long tenantId, long ruleId, OverrideScopeType scopeType,
                                        String targetId, Long excludeId) {
        LambdaQueryWrapper<CommissionRuleOverrideEntity> wrapper = new LambdaQueryWrapper<CommissionRuleOverrideEntity>()
                .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                .eq(CommissionRuleOverrideEntity::getRuleId, ruleId)
                .eq(CommissionRuleOverrideEntity::getScopeType, scopeType)
                .eq(CommissionRuleOverrideEntity::getExternalTargetId, targetId)
                .isNull(CommissionRuleOverrideEntity::getDeletedAt);
        if (excludeId != null) {
            wrapper.ne(CommissionRuleOverrideEntity::getId, excludeId);
        }
        Long count = overrideMapper.selectCount(wrapper);
        if (count != null && count > 0) {
            throw duplicateOverride();
        }
    }

    private RuleConfigPayload normalizeMainPayload(CommissionStrategyType strategyType, RuleConfigPayload payload) {
        if (payload == null) {
            throw invalid("规则配置不能为空");
        }
        CalculationMode mode = payload.calculationMode() == null ? CalculationMode.RATE_BPS : payload.calculationMode();
        if (mode == CalculationMode.FIXED_AMOUNT) {
            throw invalid("主规则仅允许 RATE_BPS 计算模式");
        }
        return new RuleConfigPayload(strategyType, mode, payload.levelRates(), payload.tierDiffRates(),
                payload.levelFixedPerUnit(), payload.tierDiffFixedPerUnit());
    }

    private void validateMainRule(long ruleId, CommissionStrategyType strategyType, String configJson,
                                  TenantSettingSnapshot setting) {
        try {
            CommissionRuleSpec spec = codec.toRuleSpec(ruleId, strategyType, configJson);
            validateDepthKeys(spec, setting.maxCommissionDepth());
            ruleValidator.validate(spec, policy(setting));
        } catch (CommissionDomainException e) {
            throw invalid(e.getMessage());
        }
    }

    private String validateAndSerializeOverride(long tenantId, CommissionRuleEntity mainRule,
                                                OverrideScopeType scopeType, String targetId,
                                                RuleConfigPayload payload) {
        if (payload == null) {
            throw invalid("参与分润的覆盖规则必须提供配置");
        }
        CalculationMode mode = payload.calculationMode() == null ? CalculationMode.RATE_BPS : payload.calculationMode();
        RuleConfigPayload normalized = new RuleConfigPayload(payload.strategyType(), mode,
                payload.levelRates(), payload.tierDiffRates(),
                payload.levelFixedPerUnit(), payload.tierDiffFixedPerUnit());
        String configJson = codec.serialize(normalized);
        try {
            CommissionRuleSpec spec = codec.toOverrideRuleSpec(0L, mainRule.getStrategyType(), configJson);
            TenantSettingSnapshot setting = tenantQueryFacade.getTenantSetting(tenantId);
            validateDepthKeys(spec, setting.maxCommissionDepth());
            ruleValidator.validateOverride(new ItemOverrideSpec(scopeType, targetId, true, spec), policy(setting));
        } catch (CommissionDomainException e) {
            throw invalid(e.getMessage());
        }
        return configJson;
    }

    private void validateDepthKeys(CommissionRuleSpec spec, int maxCommissionDepth) {
        for (Integer depth : spec.levelRates().keySet()) {
            if (depth == null || depth < 1 || depth > maxCommissionDepth) {
                throw invalid("多级分润深度 " + depth + " 必须在 1.." + maxCommissionDepth + " 之间");
            }
        }
        for (Integer depth : spec.levelFixedPerUnit().keySet()) {
            if (depth == null || depth < 1 || depth > maxCommissionDepth) {
                throw invalid("多级分润深度 " + depth + " 必须在 1.." + maxCommissionDepth + " 之间");
            }
        }
    }

    private TenantCommissionPolicy policy(TenantSettingSnapshot setting) {
        return new TenantCommissionPolicy(setting.selfPurchaseCommission(), setting.maxCommissionDepth(),
                RateBps.of(properties.getMaxTotalRateBps()));
    }

    private void clearOtherDefaults(long tenantId, Long excludeRuleId) {
        LambdaUpdateWrapper<CommissionRuleEntity> wrapper = new LambdaUpdateWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .eq(CommissionRuleEntity::getIsDefault, true)
                .isNull(CommissionRuleEntity::getDeletedAt)
                .set(CommissionRuleEntity::getIsDefault, false)
                .set(CommissionRuleEntity::getUpdatedAt, LocalDateTime.now());
        if (excludeRuleId != null) {
            wrapper.ne(CommissionRuleEntity::getId, excludeRuleId);
        }
        ruleMapper.update(null, wrapper);
    }

    private OverrideScopeType requireScopeType(OverrideScopeType scopeType) {
        if (scopeType == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "覆盖维度不能为空");
        }
        return scopeType;
    }

    private String requireTargetId(String targetId) {
        if (targetId == null || targetId.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "覆盖目标 ID 不能为空");
        }
        return targetId.trim();
    }

    private void evictAfterCommit(long tenantId) {
        ActiveRuleCacheInvalidator invalidator = cacheInvalidatorProvider.getIfAvailable();
        if (invalidator == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invokeInvalidator(invalidator, tenantId);
                }
            });
        } else {
            invokeInvalidator(invalidator, tenantId);
        }
    }

    private static void invokeInvalidator(ActiveRuleCacheInvalidator invalidator, long tenantId) {
        try {
            invalidator.evictAfterCommit(tenantId);
        } catch (RuntimeException e) {
            log.warn("分润规则缓存失效回调失败，tenantId={}: {}", tenantId, e.getMessage());
        }
    }

    private CommissionRuleDetailView toDetail(CommissionRuleEntity rule,
                                              List<CommissionRuleOverrideEntity> overrides) {
        List<CommissionRuleOverrideView> overrideViews = overrides.stream()
                .map(this::toOverrideView)
                .toList();
        return new CommissionRuleDetailView(toRuleView(rule), overrideViews);
    }

    private CommissionRuleView toRuleView(CommissionRuleEntity entity) {
        RuleConfigPayload payload = codec.parse(entity.getRuleConfigJson());
        return new CommissionRuleView(
                entity.getId(),
                entity.getRuleName(),
                entity.getVersion() == null ? 0 : entity.getVersion(),
                entity.getStrategyType(),
                payload,
                Boolean.TRUE.equals(entity.getIsDefault()),
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private CommissionRuleOverrideView toOverrideView(CommissionRuleOverrideEntity entity) {
        RuleConfigPayload payload = entity.getOverrideConfigJson() == null
                ? null : codec.parse(entity.getOverrideConfigJson());
        return new CommissionRuleOverrideView(
                entity.getId(),
                entity.getRuleId(),
                entity.getScopeType(),
                entity.getExternalTargetId(),
                Boolean.TRUE.equals(entity.getParticipate()),
                payload,
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.COMMISSION_RULE_INVALID, message);
    }

    private static BusinessException duplicateOverride() {
        return new BusinessException(ErrorCode.COMMISSION_OVERRIDE_EXISTS,
                "同一分润规则下已存在相同维度与目标的覆盖配置");
    }

}
