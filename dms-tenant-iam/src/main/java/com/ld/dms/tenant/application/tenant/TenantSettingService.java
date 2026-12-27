package com.ld.dms.tenant.application.tenant;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import com.ld.dms.tenant.domain.TenantSettingValidator;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户端业务规则配置服务：校验边界后更新 tnt_tenant_setting 并失效短缓存。
 */
@Service
public class TenantSettingService {

    private static final String TARGET_SETTING = "TENANT_SETTING";
    private static final String ACTION_UPDATE = "TENANT_SETTING_UPDATE";

    private final TenantQueryFacade tenantQueryFacade;
    private final TenantSettingMapper tenantSettingMapper;
    private final TenantCacheService tenantCacheService;

    public TenantSettingService(TenantQueryFacade tenantQueryFacade,
                                TenantSettingMapper tenantSettingMapper,
                                TenantCacheService tenantCacheService) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.tenantSettingMapper = tenantSettingMapper;
        this.tenantCacheService = tenantCacheService;
    }

    public TenantSettingSnapshot getCurrentSetting() {
        return tenantQueryFacade.getTenantSetting(TenantContext.requireTenantId());
    }

    @Transactional
    public TenantSettingSnapshot updateCurrentSetting(UpdateTenantSettingCommand cmd, long operatorId, String clientIp) {
        if (cmd == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "配置命令不能为空");
        }
        TenantSettingValidator.validate(cmd.settlementWindowDays(), cmd.maxCommissionDepth(),
                cmd.withdrawMinAmount(), cmd.withdrawFeeRateBps(), cmd.withdrawAutoApproveLimit());
        long tenantId = TenantContext.requireTenantId();

        Long existing = tenantSettingMapper.selectCount(new QueryWrapper<TenantSettingEntity>()
                .eq("tenant_id", tenantId)
                .isNull("deleted_at"));
        if (existing == null || existing == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "租户配置不存在");
        }
        TenantSettingEntity update = new TenantSettingEntity();
        update.setAutoApproveDistributor(cmd.autoApproveDistributor());
        update.setSelfPurchaseCommission(cmd.selfPurchaseCommission());
        update.setSettlementWindowDays(cmd.settlementWindowDays());
        update.setMaxCommissionDepth(cmd.maxCommissionDepth());
        update.setWithdrawMinAmount(cmd.withdrawMinAmount());
        update.setWithdrawFeeRateBps(cmd.withdrawFeeRateBps());
        update.setWithdrawAutoApproveLimit(cmd.withdrawAutoApproveLimit());
        tenantSettingMapper.update(update, new UpdateWrapper<TenantSettingEntity>()
                .eq("tenant_id", tenantId)
                .isNull("deleted_at"));
        tenantCacheService.evictTenantSetting(tenantId);

        TenantAudit.log(tenantId, operatorId, ACTION_UPDATE, TARGET_SETTING, String.valueOf(tenantId),
                TenantAudit.RESULT_SUCCESS, clientIp, null);
        return new TenantSettingSnapshot(tenantId,
                cmd.autoApproveDistributor(),
                cmd.selfPurchaseCommission(),
                cmd.settlementWindowDays(),
                cmd.maxCommissionDepth(),
                cmd.withdrawMinAmount(),
                cmd.withdrawFeeRateBps(),
                cmd.withdrawAutoApproveLimit());
    }
}
