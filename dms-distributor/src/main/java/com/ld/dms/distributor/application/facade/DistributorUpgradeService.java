package com.ld.dms.distributor.application.facade;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorUpgradeFacade;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import com.ld.dms.distributor.domain.TierChangeType;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.domain.UpgradeRule;
import com.ld.dms.distributor.domain.UpgradeRuleCodec;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierChangeLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 订单结算自动晋升引擎：消费幂等 → 累加个人结算业绩 → 命中最高满足等级直接跳级（一期只升不降，退款不回扣）。
 */
@Service
public class DistributorUpgradeService implements DistributorUpgradeFacade {

    static final String CONSUMER_GROUP = "DST_UPGRADE";
    private static final String REASON_AUTO_UPGRADE = "订单结算自动晋升";

    private final DistributorMapper distributorMapper;
    private final TierMapper tierMapper;
    private final TierChangeLogMapper tierChangeLogMapper;
    private final EventConsumeIdempotencyPort idempotencyPort;

    public DistributorUpgradeService(DistributorMapper distributorMapper,
                                     TierMapper tierMapper,
                                     TierChangeLogMapper tierChangeLogMapper,
                                     EventConsumeIdempotencyPort idempotencyPort) {
        this.distributorMapper = distributorMapper;
        this.tierMapper = tierMapper;
        this.tierChangeLogMapper = tierChangeLogMapper;
        this.idempotencyPort = idempotencyPort;
    }

    @Override
    @Transactional
    public void onOrderSettled(long tenantId, long orderId, long directDistributorId, long commissionableAmountFen) {
        TenantContext.runInTenant(tenantId, () -> doOnOrderSettled(tenantId, orderId, directDistributorId, commissionableAmountFen));
    }

    private void doOnOrderSettled(long tenantId, long orderId, long directDistributorId, long commissionableAmountFen) {
        if (commissionableAmountFen < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "可计佣金额不能为负数");
        }
        if (!idempotencyPort.tryAcquire(tenantId, CONSUMER_GROUP, "ORDER_SETTLED:" + orderId)) {
            return;
        }
        DistributorEntity distributor = distributorMapper.selectOne(new LambdaQueryWrapper<DistributorEntity>()
                .eq(DistributorEntity::getTenantId, tenantId)
                .eq(DistributorEntity::getId, directDistributorId)
                .isNull(DistributorEntity::getDeletedAt));
        if (distributor == null || distributor.getStatus() == DistributorStatus.TERMINATED) {
            return;
        }
        distributorMapper.update(null, new LambdaUpdateWrapper<DistributorEntity>()
                .eq(DistributorEntity::getTenantId, tenantId)
                .eq(DistributorEntity::getId, directDistributorId)
                .isNull(DistributorEntity::getDeletedAt)
                .setSql("settled_sales_amount = settled_sales_amount + {0}", commissionableAmountFen)
                .setSql("settled_order_count = settled_order_count + 1"));

        if (distributor.getStatus() != DistributorStatus.ACTIVE) {
            return;
        }
        DistributorEntity latest = distributorMapper.selectOne(new LambdaQueryWrapper<DistributorEntity>()
                .eq(DistributorEntity::getTenantId, tenantId)
                .eq(DistributorEntity::getId, directDistributorId)
                .isNull(DistributorEntity::getDeletedAt));
        if (latest == null) {
            return;
        }
        long settledSalesAmount = latest.getSettledSalesAmount() == null ? 0L : latest.getSettledSalesAmount();
        int settledOrderCount = latest.getSettledOrderCount() == null ? 0 : latest.getSettledOrderCount();
        int directActiveCount = latest.getDirectActiveCount() == null ? 0 : latest.getDirectActiveCount();
        int currentTierLevel = latest.getTierLevel() == null ? 0 : latest.getTierLevel();

        List<TierEntity> tiers = tierMapper.selectList(new LambdaQueryWrapper<TierEntity>()
                .eq(TierEntity::getTenantId, tenantId)
                .isNull(TierEntity::getDeletedAt)
                .gt(TierEntity::getTierLevel, currentTierLevel)
                .orderByDesc(TierEntity::getTierLevel));
        if (tiers == null || tiers.isEmpty()) {
            return;
        }
        TierEntity target = null;
        for (TierEntity tier : tiers) {
            UpgradeRule rule = UpgradeRuleCodec.deserialize(tier.getUpgradeRuleJson());
            if (rule.matches(settledSalesAmount, settledOrderCount, directActiveCount)) {
                target = tier;
                break;
            }
        }
        if (target == null) {
            return;
        }
        distributorMapper.update(null, new LambdaUpdateWrapper<DistributorEntity>()
                .eq(DistributorEntity::getTenantId, tenantId)
                .eq(DistributorEntity::getId, directDistributorId)
                .isNull(DistributorEntity::getDeletedAt)
                .set(DistributorEntity::getTierId, target.getId())
                .set(DistributorEntity::getTierLevel, target.getTierLevel()));

        TierChangeLogEntity log = new TierChangeLogEntity();
        log.setTenantId(tenantId);
        log.setDistributorId(directDistributorId);
        log.setOldTierId(latest.getTierId());
        log.setNewTierId(target.getId());
        log.setChangeType(TierChangeType.AUTO_UPGRADE);
        log.setTriggerOrderId(orderId);
        log.setReason(REASON_AUTO_UPGRADE);
        tierChangeLogMapper.insert(log);
    }
}
