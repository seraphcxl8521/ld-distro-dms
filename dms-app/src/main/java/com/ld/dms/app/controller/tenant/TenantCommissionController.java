package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordDetailView;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.application.rule.CommissionRuleCommandService;
import com.ld.dms.commission.application.rule.CommissionRuleDetailView;
import com.ld.dms.commission.application.rule.CommissionRuleOverrideView;
import com.ld.dms.commission.application.rule.CommissionRuleView;
import com.ld.dms.commission.application.rule.CommissionSimulateService;
import com.ld.dms.commission.application.rule.CreateOverrideCommand;
import com.ld.dms.commission.application.rule.CreateRuleCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionResult;
import com.ld.dms.commission.application.rule.UpdateOverrideCommand;
import com.ld.dms.commission.application.rule.UpdateRuleCommand;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/tenant/v1/commission")
public class TenantCommissionController {

    private final CommissionRuleCommandService commissionRuleCommandService;
    private final CommissionSimulateService commissionSimulateService;
    private final CommissionQueryService commissionQueryService;

    public TenantCommissionController(CommissionRuleCommandService commissionRuleCommandService,
                                      CommissionSimulateService commissionSimulateService,
                                      CommissionQueryService commissionQueryService) {
        this.commissionRuleCommandService = commissionRuleCommandService;
        this.commissionSimulateService = commissionSimulateService;
        this.commissionQueryService = commissionQueryService;
    }

    @SaCheckPermission(value = "commission:rule:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/rules")
    public ApiResponse<PageResult<CommissionRuleView>> listRules(
            @RequestParam(required = false) RuleStatus status,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        return TenantControllerSupport.success(commissionRuleCommandService.listRules(status, pageNo, pageSize));
    }

    @SaCheckPermission(value = "commission:rule:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/rules/{ruleId}")
    public ApiResponse<CommissionRuleDetailView> getRuleDetail(@PathVariable long ruleId) {
        return TenantControllerSupport.success(commissionRuleCommandService.getRuleDetail(ruleId));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/rules")
    public ApiResponse<CommissionRuleDetailView> createRule(@Valid @RequestBody CreateRuleRequest request) {
        return TenantControllerSupport.success(commissionRuleCommandService.createRule(
                new CreateRuleCommand(request.ruleName(), request.strategyType(),
                        request.ruleConfig().toPayload(), request.status(),
                        Boolean.TRUE.equals(request.isDefault()))));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping("/rules/{ruleId}")
    public ApiResponse<CommissionRuleDetailView> updateRule(@PathVariable long ruleId,
                                                            @Valid @RequestBody UpdateRuleRequest request) {
        return TenantControllerSupport.success(commissionRuleCommandService.updateRule(ruleId,
                new UpdateRuleCommand(request.ruleName(), request.strategyType(),
                        request.ruleConfig().toPayload())));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/rules/{ruleId}/activate")
    public ApiResponse<CommissionRuleDetailView> activateRule(
            @PathVariable long ruleId,
            @RequestBody(required = false) ActivateRuleRequest request) {
        boolean setDefault = request == null || request.effectiveSetDefault();
        return TenantControllerSupport.success(commissionRuleCommandService.activateRule(ruleId, setDefault));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/rules/{ruleId}/deactivate")
    public ApiResponse<CommissionRuleDetailView> deactivateRule(@PathVariable long ruleId) {
        return TenantControllerSupport.success(commissionRuleCommandService.deactivateRule(ruleId));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @DeleteMapping("/rules/{ruleId}")
    public ApiResponse<Void> deleteRule(@PathVariable long ruleId) {
        commissionRuleCommandService.deleteRule(ruleId);
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "commission:rule:read", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/rules/{ruleId}/simulate")
    public ApiResponse<SimulateCommissionResponse> simulateRule(
            @PathVariable long ruleId,
            @Valid @RequestBody SimulateCommissionRequest request) {
        SimulateCommissionResult result = commissionSimulateService.simulate(ruleId, request.toCommand());
        return TenantControllerSupport.success(SimulateCommissionResponse.from(result));
    }

    @SaCheckPermission(value = "commission:rule:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/rules/{ruleId}/overrides")
    public ApiResponse<List<CommissionRuleOverrideView>> listOverrides(@PathVariable long ruleId) {
        return TenantControllerSupport.success(commissionRuleCommandService.listOverrides(ruleId));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/rules/{ruleId}/overrides")
    public ApiResponse<CommissionRuleOverrideView> createOverride(
            @PathVariable long ruleId,
            @Valid @RequestBody CreateOverrideRequest request) {
        return TenantControllerSupport.success(commissionRuleCommandService.createOverride(ruleId,
                new CreateOverrideCommand(request.scopeType(), request.externalTargetId(),
                        Boolean.TRUE.equals(request.participate()),
                        request.overrideConfig() == null ? null : request.overrideConfig().toPayload())));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping("/rules/{ruleId}/overrides/{overrideId}")
    public ApiResponse<CommissionRuleOverrideView> updateOverride(
            @PathVariable long ruleId,
            @PathVariable long overrideId,
            @Valid @RequestBody UpdateOverrideRequest request) {
        return TenantControllerSupport.success(commissionRuleCommandService.updateOverride(ruleId, overrideId,
                new UpdateOverrideCommand(request.scopeType(), request.externalTargetId(),
                        Boolean.TRUE.equals(request.participate()),
                        request.overrideConfig() == null ? null : request.overrideConfig().toPayload())));
    }

    @SaCheckPermission(value = "commission:rule:write", type = IamStpKit.TYPE_TENANT)
    @DeleteMapping("/rules/{ruleId}/overrides/{overrideId}")
    public ApiResponse<Void> deleteOverride(@PathVariable long ruleId, @PathVariable long overrideId) {
        commissionRuleCommandService.deleteOverride(ruleId, overrideId);
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "commission:record:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/records")
    public ApiResponse<PageResult<CommissionRecordView>> listRecords(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Long beneficiaryDistributorId,
            @RequestParam(required = false) CommissionStatus status,
            @RequestParam(required = false) CommissionType commissionType,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(commissionQueryService.pageRecords(
                new CommissionRecordQuery(orderId, beneficiaryDistributorId, status, commissionType,
                        timeField, from, to, page.pageNo(), page.pageSize(), sortBy, sortDir)));
    }

    @SaCheckPermission(value = "commission:record:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/records/{recordId}")
    public ApiResponse<CommissionRecordDetailView> getRecordDetail(@PathVariable long recordId) {
        return TenantControllerSupport.success(commissionQueryService.getRecordDetail(recordId));
    }

    @SaCheckPermission(value = "commission:record:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/reversals")
    public ApiResponse<PageResult<CommissionReversalView>> listReversals(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Long reverseOrderId,
            @RequestParam(required = false) Long beneficiaryDistributorId,
            @RequestParam(required = false) ReversalSourceStatus sourceStatus,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(commissionQueryService.pageReversals(
                new CommissionReversalQuery(orderId, reverseOrderId, beneficiaryDistributorId, sourceStatus,
                        timeField, from, to, page.pageNo(), page.pageSize(), sortBy, sortDir)));
    }
}
