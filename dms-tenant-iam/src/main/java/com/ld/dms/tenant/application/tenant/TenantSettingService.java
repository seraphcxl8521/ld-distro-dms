package com.ld.dms.tenant.application.tenant;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantBrandingView;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.domain.TenantEntity;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import com.ld.dms.tenant.domain.TenantSettingValidator;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import com.ld.dms.tenant.infrastructure.mapper.TenantMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Pattern;

/**
 * 租户端业务规则配置服务：校验边界后更新 tnt_tenant_setting 并失效短缓存。
 */
@Service
public class TenantSettingService {

    private static final String TARGET_SETTING = "TENANT_SETTING";
    private static final String TARGET_TENANT = "TENANT";
    private static final String ACTION_UPDATE = "TENANT_SETTING_UPDATE";
    private static final String ACTION_BRANDING_UPDATE = "TENANT_BRANDING_UPDATE";
    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern IMAGE_DATA_URL = Pattern.compile(
            "^data:image/(png|jpeg|jpg|gif|webp|svg\\+xml);base64,[A-Za-z0-9+/=]+$");
    private static final int MAX_LOGO_DATA_URL_LENGTH = 400_000;
    private static final int MAX_LOGO_URL_LENGTH = 512;

    private final TenantQueryFacade tenantQueryFacade;
    private final TenantSettingMapper tenantSettingMapper;
    private final TenantCacheService tenantCacheService;
    private final TenantMapper tenantMapper;

    public TenantSettingService(TenantQueryFacade tenantQueryFacade,
                                TenantSettingMapper tenantSettingMapper,
                                TenantCacheService tenantCacheService,
                                TenantMapper tenantMapper) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.tenantSettingMapper = tenantSettingMapper;
        this.tenantCacheService = tenantCacheService;
        this.tenantMapper = tenantMapper;
    }

    public TenantSettingSnapshot getCurrentSetting() {
        return tenantQueryFacade.getTenantSetting(TenantContext.requireTenantId());
    }

    public TenantBrandingView getCurrentBranding() {
        return tenantQueryFacade.getTenantBranding(TenantContext.requireTenantId());
    }

    @Transactional
    public TenantBrandingView updateCurrentBranding(UpdateTenantBrandingCommand cmd,
                                                    long operatorId,
                                                    String clientIp) {
        if (cmd == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "品牌配置命令不能为空");
        }
        String tenantName = cmd.tenantName() == null ? "" : cmd.tenantName().trim();
        if (tenantName.isEmpty() || tenantName.length() > 128) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "租户名称长度需在 1-128 个字符之间");
        }
        String themeColor = normalizeThemeColor(cmd.themeColor());
        String logoUrl = normalizeLogoUrl(cmd.logoUrl());
        long tenantId = TenantContext.requireTenantId();

        TenantEntity existing = tenantMapper.selectOne(new QueryWrapper<TenantEntity>()
                .eq("id", tenantId)
                .isNull("deleted_at"));
        if (existing == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "租户不存在");
        }
        TenantEntity update = new TenantEntity();
        update.setTenantName(tenantName);
        update.setLogoUrl(logoUrl);
        update.setThemeColor(themeColor);
        tenantMapper.update(update, new UpdateWrapper<TenantEntity>()
                .eq("id", tenantId)
                .isNull("deleted_at"));
        tenantCacheService.evictTenant(tenantId, existing.getTenantCode());

        TenantAudit.log(tenantId, operatorId, ACTION_BRANDING_UPDATE, TARGET_TENANT, String.valueOf(tenantId),
                TenantAudit.RESULT_SUCCESS, clientIp,
                "tenantName=" + tenantName + ",themeColor=" + (themeColor == null ? "" : themeColor)
                        + ",logoConfigured=" + (logoUrl != null));
        return new TenantBrandingView(tenantId, tenantName, logoUrl, themeColor);
    }

    private static String normalizeThemeColor(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String color = value.trim();
        if (!HEX_COLOR.matcher(color).matches()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "主题色格式应为 #RRGGBB");
        }
        return color.toLowerCase();
    }

    private static String normalizeLogoUrl(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String logo = value.trim();
        if (logo.startsWith("data:image/")) {
            if (logo.length() > MAX_LOGO_DATA_URL_LENGTH || !IMAGE_DATA_URL.matcher(logo).matches()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "标志图仅支持不超过 300KB 的 PNG/JPEG/GIF/WebP/SVG 图片");
            }
            return logo;
        }
        if ((logo.startsWith("http://") || logo.startsWith("https://") || logo.startsWith("/"))
                && logo.length() <= MAX_LOGO_URL_LENGTH) {
            return logo;
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "标志图地址需为 http(s) 链接、站内路径或上传的图片");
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
