package com.ld.dms.app.controller.distributor;

import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.distributor.application.portal.DirectSubordinateView;
import com.ld.dms.distributor.application.portal.DistributorPortalService;
import com.ld.dms.distributor.application.portal.DistributorProfileView;
import com.ld.dms.distributor.application.portal.DistributorUpgradeProgressView;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/distributor/v1/portal")
public class DistributorPortalController {

    private final DistributorPortalService distributorPortalService;

    public DistributorPortalController(DistributorPortalService distributorPortalService) {
        this.distributorPortalService = distributorPortalService;
    }

    @GetMapping("/profile")
    public ApiResponse<DistributorProfileView> getProfile() {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return DistributorControllerSupport.success(distributorPortalService.getProfile(distributorId));
    }

    @GetMapping("/team/direct")
    public ApiResponse<PageResult<DirectSubordinateView>> listDirectSubordinates(
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return DistributorControllerSupport.success(distributorPortalService.listDirectSubordinates(
                distributorId, PageQuery.of(pageNo, pageSize)));
    }

    @GetMapping("/upgrade-progress")
    public ApiResponse<DistributorUpgradeProgressView> getUpgradeProgress() {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return DistributorControllerSupport.success(distributorPortalService.getUpgradeProgress(distributorId));
    }
}
