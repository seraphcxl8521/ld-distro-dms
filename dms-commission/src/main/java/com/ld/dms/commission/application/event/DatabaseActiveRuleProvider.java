package com.ld.dms.commission.application.event;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.ItemOverrideSpec;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleOverrideEntity;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 数据库版生效规则查询：读取租户唯一 ACTIVE 默认规则及其未删除覆盖项并转换为纯领域规格。
 */
public class DatabaseActiveRuleProvider implements ActiveRuleProvider {

    private final CommissionRuleMapper ruleMapper;
    private final CommissionRuleOverrideMapper overrideMapper;
    private final RuleConfigCodec ruleConfigCodec;

    public DatabaseActiveRuleProvider(CommissionRuleMapper ruleMapper,
                                      CommissionRuleOverrideMapper overrideMapper,
                                      RuleConfigCodec ruleConfigCodec) {
        this.ruleMapper = Objects.requireNonNull(ruleMapper, "ruleMapper");
        this.overrideMapper = Objects.requireNonNull(overrideMapper, "overrideMapper");
        this.ruleConfigCodec = Objects.requireNonNull(ruleConfigCodec, "ruleConfigCodec");
    }

    @Override
    public Optional<ActiveRuleSnapshot> getActiveDefaultRule(long tenantId) {
        Page<CommissionRuleEntity> pageResult = ruleMapper.selectPage(new Page<>(1, 1, false),
                new LambdaQueryWrapper<CommissionRuleEntity>()
                        .eq(CommissionRuleEntity::getTenantId, tenantId)
                        .eq(CommissionRuleEntity::getStatus, RuleStatus.ACTIVE)
                        .eq(CommissionRuleEntity::getIsDefault, true)
                        .isNull(CommissionRuleEntity::getDeletedAt)
                        .orderByDesc(CommissionRuleEntity::getId));
        List<CommissionRuleEntity> records = pageResult == null ? null : pageResult.getRecords();
        if (records == null || records.isEmpty()) {
            return Optional.empty();
        }
        CommissionRuleEntity rule = records.get(0);
        CommissionRuleSpec defaultRule = ruleConfigCodec.toRuleSpec(
                rule.getId(), rule.getStrategyType(), rule.getRuleConfigJson());
        List<CommissionRuleOverrideEntity> overrideEntities = overrideMapper.selectList(
                new LambdaQueryWrapper<CommissionRuleOverrideEntity>()
                        .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                        .eq(CommissionRuleOverrideEntity::getRuleId, rule.getId())
                        .isNull(CommissionRuleOverrideEntity::getDeletedAt));
        List<ItemOverrideSpec> overrides = overrideEntities == null
                ? List.of()
                : overrideEntities.stream().map(entity -> toOverrideSpec(entity, rule.getStrategyType())).toList();
        return Optional.of(new ActiveRuleSnapshot(rule.getId(), defaultRule, overrides));
    }

    private ItemOverrideSpec toOverrideSpec(CommissionRuleOverrideEntity entity, CommissionStrategyType fallback) {
        boolean participate = Boolean.TRUE.equals(entity.getParticipate());
        CommissionRuleSpec overrideRule = participate
                ? ruleConfigCodec.toOverrideRuleSpec(entity.getId(), fallback, entity.getOverrideConfigJson())
                : null;
        return new ItemOverrideSpec(entity.getScopeType(), entity.getExternalTargetId(), participate, overrideRule);
    }
}
