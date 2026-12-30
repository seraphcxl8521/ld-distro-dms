package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.distributor.application.tenant.AdjustTierCommand;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.DistributorPageQuery;
import com.ld.dms.distributor.application.tenant.DistributorSummaryView;
import com.ld.dms.distributor.application.tenant.PlainMobileView;
import com.ld.dms.distributor.application.tenant.RejectDistributorCommand;
import com.ld.dms.distributor.application.tenant.ReparentLogView;
import com.ld.dms.distributor.application.tenant.ResetDistributorPasswordCommand;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tenant.TierChangeLogView;
import com.ld.dms.distributor.application.tree.DistributorTreeService;
import com.ld.dms.distributor.application.tree.ReparentCommand;
import com.ld.dms.distributor.application.tree.ReparentResultView;
import com.ld.dms.distributor.application.tree.SubtreeNodeView;
import com.ld.dms.distributor.application.tree.TerminateDistributorCommand;
import com.ld.dms.distributor.application.tree.TerminateResultView;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tenant/v1/distributors")
public class TenantDistributorController {

    private final TenantDistributorService tenantDistributorService;
    private final DistributorTreeService distributorTreeService;

    public TenantDistributorController(TenantDistributorService tenantDistributorService,
                                       DistributorTreeService distributorTreeService) {
        this.tenantDistributorService = tenantDistributorService;
        this.distributorTreeService = distributorTreeService;
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<PageResult<DistributorSummaryView>> listDistributors(
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) DistributorStatus status,
            @RequestParam(required = false) Long tierId,
            @RequestParam(required = false) String distributorNo,
            @RequestParam(required = false) String inviteCode,
            @RequestParam(required = false) String mobile,
            @RequestParam(required = false) String keyword) {
        return TenantControllerSupport.success(tenantDistributorService.listDistributors(
                new DistributorPageQuery(PageQuery.of(pageNo, pageSize), status, tierId,
                        distributorNo, inviteCode, mobile, keyword)));
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/tree")
    public ApiResponse<List<DistributorSummaryView>> listDistributorTree(
            @RequestParam(required = false) DistributorStatus status,
            @RequestParam(required = false) Long tierId,
            @RequestParam(required = false) String distributorNo,
            @RequestParam(required = false) String inviteCode,
            @RequestParam(required = false) String mobile,
            @RequestParam(required = false) String keyword) {
        return TenantControllerSupport.success(tenantDistributorService.listDistributorTree(
                new DistributorPageQuery(null, status, tierId, distributorNo, inviteCode, mobile, keyword)));
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}")
    public ApiResponse<DistributorDetailView> getDistributor(@PathVariable long id) {
        return TenantControllerSupport.success(tenantDistributorService.getDistributor(id));
    }

    @SaCheckPermission(value = {"distributor:read", "pii:decrypt"}, type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}/plain-mobile")
    public ApiResponse<PlainMobileView> revealPlainMobile(@PathVariable long id,
                                                          HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(tenantDistributorService.revealPlainMobile(
                id, IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:status:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping
    public ApiResponse<DistributorDetailView> createDistributor(@Valid @RequestBody CreateDistributorRequest request,
                                                               HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(tenantDistributorService.createDistributor(
                new CreateDistributorCommand(request.mobile(), request.password(), request.nickname(),
                        request.parentId(), request.tierId()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:audit", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/approve")
    public ApiResponse<DistributorDetailView> approveDistributor(@PathVariable long id,
                                                                 HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(tenantDistributorService.approve(
                id, IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:audit", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/reject")
    public ApiResponse<DistributorDetailView> rejectDistributor(@PathVariable long id,
                                                                @Valid @RequestBody RejectDistributorRequest request,
                                                                HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(tenantDistributorService.reject(
                id, new RejectDistributorCommand(request.reason()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:status:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/freeze")
    public ApiResponse<DistributorDetailView> freezeDistributor(@PathVariable long id,
                                                                @Valid @RequestBody FreezeDistributorRequest request,
                                                                HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(tenantDistributorService.freeze(
                id, request.reason(), IamStpKit.TENANT.getLoginIdAsLong(),
                TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:status:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/unfreeze")
    public ApiResponse<DistributorDetailView> unfreezeDistributor(@PathVariable long id,
                                                                  @Valid @RequestBody UnfreezeDistributorRequest request,
                                                                  HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(tenantDistributorService.unfreeze(
                id, request.reason(), IamStpKit.TENANT.getLoginIdAsLong(),
                TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:tier:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/tier")
    public ApiResponse<DistributorDetailView> adjustTier(@PathVariable long id,
                                                         @Valid @RequestBody AdjustTierRequest request,
                                                         HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(tenantDistributorService.adjustTier(
                id, new AdjustTierCommand(request.targetTierId(), request.reason()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:status:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/reset-password")
    public ApiResponse<Void> resetPassword(@PathVariable long id,
                                           @Valid @RequestBody ResetDistributorPasswordRequest request,
                                           HttpServletRequest httpRequest) {
        tenantDistributorService.resetPassword(id,
                new ResetDistributorPasswordCommand(request.newPassword()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "distributor:reparent", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/reparent")
    public ApiResponse<ReparentResultView> reparent(@PathVariable long id,
                                                    @Valid @RequestBody ReparentDistributorRequest request,
                                                    HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(distributorTreeService.reparent(
                id, new ReparentCommand(request.newParentId(), request.reason()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:status:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/terminate")
    public ApiResponse<TerminateResultView> terminate(@PathVariable long id,
                                                      @Valid @RequestBody TerminateDistributorRequest request,
                                                      HttpServletRequest httpRequest) {
        return TenantControllerSupport.success(distributorTreeService.terminate(
                id, new TerminateDistributorCommand(request.reason(), request.forceClearanceConfirmed()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest)));
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}/subtree")
    public ApiResponse<List<SubtreeNodeView>> listSubtree(@PathVariable long id,
                                                          @RequestParam(required = false) Integer maxRelativeDepth) {
        return TenantControllerSupport.success(distributorTreeService.listSubtree(id, maxRelativeDepth));
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}/tier-logs")
    public ApiResponse<List<TierChangeLogView>> listTierLogs(@PathVariable long id) {
        return TenantControllerSupport.success(tenantDistributorService.listTierChangeLogs(id));
    }

    @SaCheckPermission(value = "distributor:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}/reparent-logs")
    public ApiResponse<List<ReparentLogView>> listReparentLogs(@PathVariable long id) {
        return TenantControllerSupport.success(tenantDistributorService.listReparentLogs(id));
    }
}
