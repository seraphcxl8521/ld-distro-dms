package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.tenant.api.TenantBrandingView;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.tenant.TenantSettingService;
import com.ld.dms.tenant.application.tenant.UpdateTenantBrandingCommand;
import com.ld.dms.tenant.application.tenant.UpdateTenantSettingCommand;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tenant/v1/setting")
public class TenantSettingController {

    private final TenantSettingService tenantSettingService;

    public TenantSettingController(TenantSettingService tenantSettingService) {
        this.tenantSettingService = tenantSettingService;
    }

    @SaCheckPermission(value = "tenant:setting:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<TenantSettingSnapshot> getCurrentSetting() {
        return TenantControllerSupport.success(tenantSettingService.getCurrentSetting());
    }

    @SaCheckPermission(value = "tenant:setting:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping
    public ApiResponse<TenantSettingSnapshot> updateCurrentSetting(@Valid @RequestBody UpdateSettingRequest request,
                                                                   HttpServletRequest httpRequest) {
        TenantSettingSnapshot snapshot = tenantSettingService.updateCurrentSetting(
                new UpdateTenantSettingCommand(
                        request.autoApproveDistributor(),
                        request.selfPurchaseCommission(),
                        request.settlementWindowDays(),
                        request.maxCommissionDepth(),
                        request.withdrawMinAmount(),
                        request.withdrawFeeRateBps(),
                        request.withdrawAutoApproveLimit()),
                IamStpKit.TENANT.getLoginIdAsLong(),
                TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(snapshot);
    }

    @SaCheckPermission(value = "tenant:setting:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/branding")
    public ApiResponse<TenantBrandingView> getCurrentBranding() {
        return TenantControllerSupport.success(tenantSettingService.getCurrentBranding());
    }

    @SaCheckPermission(value = "tenant:setting:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping("/branding")
    public ApiResponse<TenantBrandingView> updateCurrentBranding(@Valid @RequestBody UpdateTenantBrandingRequest request,
                                                                 HttpServletRequest httpRequest) {
        TenantBrandingView branding = tenantSettingService.updateCurrentBranding(
                new UpdateTenantBrandingCommand(request.tenantName(), request.logoUrl(), request.themeColor()),
                IamStpKit.TENANT.getLoginIdAsLong(),
                TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(branding);
    }
}
