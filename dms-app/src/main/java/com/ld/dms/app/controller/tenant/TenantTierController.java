package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.distributor.application.tier.UpdateTierCommand;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tenant/v1/tiers")
public class TenantTierController {

    private final TenantTierService tenantTierService;

    public TenantTierController(TenantTierService tenantTierService) {
        this.tenantTierService = tenantTierService;
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<List<TierView>> listTiers() {
        return TenantControllerSupport.success(tenantTierService.listTiers());
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}")
    public ApiResponse<TierView> getTier(@PathVariable long id) {
        return TenantControllerSupport.success(tenantTierService.getTier(id));
    }

    @SaCheckPermission(value = "distributor:tier:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping
    public ApiResponse<TierView> createTier(@Valid @RequestBody CreateTierRequest request) {
        return TenantControllerSupport.success(tenantTierService.createTier(
                new CreateTierCommand(request.tierCode(), request.tierName(), request.tierLevel(), request.upgradeRule())));
    }

    @SaCheckPermission(value = "distributor:tier:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping("/{id}")
    public ApiResponse<TierView> updateTier(@PathVariable long id,
                                           @Valid @RequestBody UpdateTierRequest request) {
        return TenantControllerSupport.success(tenantTierService.updateTier(id,
                new UpdateTierCommand(request.tierCode(), request.tierName(), request.tierLevel(), request.upgradeRule())));
    }

    @SaCheckPermission(value = "distributor:tier:write", type = IamStpKit.TYPE_TENANT)
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteTier(@PathVariable long id) {
        tenantTierService.deleteTier(id);
        return TenantControllerSupport.success(null);
    }
}
