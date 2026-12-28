package com.ld.dms.commission.application.rule;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.commission.domain.CommissionCalculator;
import com.ld.dms.commission.domain.CommissionCalculationResult;
import com.ld.dms.commission.domain.CommissionDomainException;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.ItemOverrideSpec;
import com.ld.dms.commission.domain.OrderItemCommissionInput;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.commission.domain.TenantCommissionPolicy;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleOverrideEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.money.Money;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 分润规则纯内存试算服务：加载规则与覆盖项后调用纯领域计算器，严禁任何数据库写入。
 */
@Service
public class CommissionSimulateService {

    private final CommissionRuleMapper ruleMapper;
    private final CommissionRuleOverrideMapper overrideMapper;
    private final RuleConfigCodec codec;
    private final CommissionProperties properties;
    private final TenantQueryFacade tenantQueryFacade;
    private final CommissionCalculator calculator = new CommissionCalculator();

    public CommissionSimulateService(CommissionRuleMapper ruleMapper,
                                     CommissionRuleOverrideMapper overrideMapper,
                                     RuleConfigCodec codec,
                                     CommissionProperties properties,
                                     TenantQueryFacade tenantQueryFacade) {
        this.ruleMapper = ruleMapper;
        this.overrideMapper = overrideMapper;
        this.codec = codec;
        this.properties = properties;
        this.tenantQueryFacade = tenantQueryFacade;
    }

    public SimulateCommissionResult simulate(long ruleId, SimulateCommissionCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "试算命令不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        CommissionRuleEntity rule = ruleMapper.selectOne(new LambdaQueryWrapper<CommissionRuleEntity>()
                .eq(CommissionRuleEntity::getTenantId, tenantId)
                .eq(CommissionRuleEntity::getId, ruleId)
                .isNull(CommissionRuleEntity::getDeletedAt));
        if (rule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分润规则不存在");
        }
        List<CommissionRuleOverrideEntity> overrideRows = overrideMapper.selectList(
                new LambdaQueryWrapper<CommissionRuleOverrideEntity>()
                        .eq(CommissionRuleOverrideEntity::getTenantId, tenantId)
                        .eq(CommissionRuleOverrideEntity::getRuleId, ruleId)
                        .isNull(CommissionRuleOverrideEntity::getDeletedAt)
                        .orderByAsc(CommissionRuleOverrideEntity::getId));
        TenantSettingSnapshot setting = tenantQueryFacade.getTenantSetting(tenantId);

        try {
            CommissionRuleSpec defaultRule = codec.toRuleSpec(
                    ruleId, rule.getStrategyType(), rule.getRuleConfigJson());
            List<ItemOverrideSpec> overrides = new ArrayList<>();
            if (overrideRows != null) {
                for (CommissionRuleOverrideEntity row : overrideRows) {
                    if (!Boolean.TRUE.equals(row.getParticipate())) {
                        overrides.add(new ItemOverrideSpec(row.getScopeType(), row.getExternalTargetId(), false, null));
                        continue;
                    }
                    CommissionRuleSpec overrideSpec = codec.toOverrideRuleSpec(
                            row.getId(), rule.getStrategyType(), row.getOverrideConfigJson());
                    overrides.add(new ItemOverrideSpec(row.getScopeType(), row.getExternalTargetId(), true, overrideSpec));
                }
            }
            TenantCommissionPolicy policy = new TenantCommissionPolicy(
                    setting.selfPurchaseCommission(),
                    setting.maxCommissionDepth(),
                    RateBps.of(properties.getMaxTotalRateBps()));
            OrderItemCommissionInput input = new OrderItemCommissionInput(
                    0L,
                    0L,
                    command.externalSkuId(),
                    command.externalCategoryId(),
                    command.quantity(),
                    Money.ofCents(command.commissionableAmountCents()),
                    command.selfPurchase(),
                    command.attributionChain(),
                    policy);
            CommissionCalculationResult result = calculator.calculate(input, defaultRule, overrides);
            return new SimulateCommissionResult(result.lines(), result.totalCommission());
        } catch (CommissionDomainException e) {
            throw new BusinessException(ErrorCode.COMMISSION_RULE_INVALID, e.getMessage());
        }
    }
}
