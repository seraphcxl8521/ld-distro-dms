package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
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
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.export.ExportFormatters;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletResponse;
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
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/tenant/v1/commission")
public class TenantCommissionController {

    private static final List<String> RECORD_EXPORT_HEADERS = List.of(
            "分润明细ID", "订单ID", "订单行ID", "受益分销商ID", "分润类型", "层级深度",
            "分润基数（元）", "分润比例（%）", "分润金额（元）", "累计冲正金额（元）",
            "状态", "结算完成时间", "全额冲正时间", "生成时间");
    private static final List<String> REVERSAL_EXPORT_HEADERS = List.of(
            "冲正流水ID", "逆向订单ID", "订单ID", "订单行ID", "原分润明细ID",
            "受益分销商ID", "冲正金额（元）", "冲正来源状态", "冲正时间");

    private final CommissionRuleCommandService commissionRuleCommandService;
    private final CommissionSimulateService commissionSimulateService;
    private final CommissionQueryService commissionQueryService;
    private final CsvExportExecutor exportExecutor;

    public TenantCommissionController(CommissionRuleCommandService commissionRuleCommandService,
                                      CommissionSimulateService commissionSimulateService,
                                      CommissionQueryService commissionQueryService,
                                      CsvExportExecutor exportExecutor) {
        this.commissionRuleCommandService = commissionRuleCommandService;
        this.commissionSimulateService = commissionSimulateService;
        this.commissionQueryService = commissionQueryService;
        this.exportExecutor = exportExecutor;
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
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        CommissionRecordQuery query = new CommissionRecordQuery(orderId, beneficiaryDistributorId, status,
                commissionType, timeField, from, to, page.pageNo(), page.pageSize(), sortBy, sortDir);
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? commissionQueryService.pageRecords(query, false)
                : commissionQueryService.pageRecords(query));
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
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        CommissionReversalQuery query = new CommissionReversalQuery(orderId, reverseOrderId,
                beneficiaryDistributorId, sourceStatus, timeField, from, to, page.pageNo(), page.pageSize(),
                sortBy, sortDir);
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? commissionQueryService.pageReversals(query, false)
                : commissionQueryService.pageReversals(query));
    }

    @SaCheckPermission(value = {"commission:record:read", "export:execute"}, mode = SaMode.AND,
            type = IamStpKit.TYPE_TENANT)
    @GetMapping("/records/export")
    public void exportRecords(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Long beneficiaryDistributorId,
            @RequestParam(required = false) CommissionStatus status,
            @RequestParam(required = false) CommissionType commissionType,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long tenantId = TenantContext.requireTenantId();
        long operatorId = IamStpKit.TENANT.getLoginIdAsLong();
        CommissionRecordQuery query = new CommissionRecordQuery(orderId, beneficiaryDistributorId,
                status, commissionType, timeField, from, to, null, null, sortBy, sortDir);
        ExportRequestContext ctx = new ExportRequestContext(tenantId, ExportChannel.TENANT, operatorId,
                "COMMISSION_RECORD", "commission-records", recordFilterSummary(query), from, to);
        exportExecutor.export(ctx, () -> commissionQueryService.countRecords(query),
                (pageNo, pageSize) -> commissionQueryService.listRecordBatch(query, pageNo, pageSize),
                RECORD_EXPORT_HEADERS, TenantCommissionController::toRecordRow, response);
    }

    @SaCheckPermission(value = {"commission:record:read", "export:execute"}, mode = SaMode.AND,
            type = IamStpKit.TYPE_TENANT)
    @GetMapping("/reversals/export")
    public void exportReversals(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Long reverseOrderId,
            @RequestParam(required = false) Long beneficiaryDistributorId,
            @RequestParam(required = false) ReversalSourceStatus sourceStatus,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long tenantId = TenantContext.requireTenantId();
        long operatorId = IamStpKit.TENANT.getLoginIdAsLong();
        CommissionReversalQuery query = new CommissionReversalQuery(orderId, reverseOrderId,
                beneficiaryDistributorId, sourceStatus, timeField, from, to, null, null, sortBy, sortDir);
        ExportRequestContext ctx = new ExportRequestContext(tenantId, ExportChannel.TENANT, operatorId,
                "COMMISSION_REVERSAL", "commission-reversals", reversalFilterSummary(query), from, to);
        exportExecutor.export(ctx, () -> commissionQueryService.countReversals(query),
                (pageNo, pageSize) -> commissionQueryService.listReversalBatch(query, pageNo, pageSize),
                REVERSAL_EXPORT_HEADERS, TenantCommissionController::toReversalRow, response);
    }

    private static List<CsvCell> toRecordRow(CommissionRecordView row) {
        return List.of(
                CsvCell.text(String.valueOf(row.id())),
                CsvCell.text(String.valueOf(row.orderId())),
                CsvCell.text(String.valueOf(row.orderItemId())),
                CsvCell.text(String.valueOf(row.beneficiaryDistributorId())),
                CsvCell.text(row.commissionType().name()),
                CsvCell.text(String.valueOf(row.depthLevel())),
                CsvCell.number(ExportFormatters.formatYuan(row.commissionableAmount())),
                CsvCell.text(ExportFormatters.formatPercent(row.rateBps())),
                CsvCell.number(ExportFormatters.formatYuan(row.commissionAmount())),
                CsvCell.number(ExportFormatters.formatYuan(row.reversedAmount())),
                CsvCell.text(row.status().name()),
                CsvCell.text(ExportFormatters.formatDateTime(row.settledAt())),
                CsvCell.text(ExportFormatters.formatDateTime(row.reversedAt())),
                CsvCell.text(ExportFormatters.formatDateTime(row.createdAt())));
    }

    private static List<CsvCell> toReversalRow(CommissionReversalView row) {
        return List.of(
                CsvCell.text(String.valueOf(row.id())),
                CsvCell.text(String.valueOf(row.reverseOrderId())),
                CsvCell.text(String.valueOf(row.orderId())),
                CsvCell.text(String.valueOf(row.orderItemId())),
                CsvCell.text(String.valueOf(row.commissionRecordId())),
                CsvCell.text(String.valueOf(row.beneficiaryDistributorId())),
                CsvCell.number(ExportFormatters.formatYuan(row.reversalAmount())),
                CsvCell.text(row.sourceStatus().name()),
                CsvCell.text(ExportFormatters.formatDateTime(row.createdAt())));
    }

    private static String recordFilterSummary(CommissionRecordQuery q) {
        List<String> parts = new ArrayList<>();
        addPart(parts, "orderId", q.orderId());
        addPart(parts, "beneficiaryDistributorId", q.beneficiaryDistributorId());
        addPart(parts, "status", q.status());
        addPart(parts, "commissionType", q.commissionType());
        addPart(parts, "timeField", q.timeField());
        addPart(parts, "from", q.from());
        addPart(parts, "to", q.to());
        addPart(parts, "sortBy", q.sortBy());
        addPart(parts, "sortDir", q.sortDir());
        return String.join(",", parts);
    }

    private static String reversalFilterSummary(CommissionReversalQuery q) {
        List<String> parts = new ArrayList<>();
        addPart(parts, "orderId", q.orderId());
        addPart(parts, "reverseOrderId", q.reverseOrderId());
        addPart(parts, "beneficiaryDistributorId", q.beneficiaryDistributorId());
        addPart(parts, "sourceStatus", q.sourceStatus());
        addPart(parts, "timeField", q.timeField());
        addPart(parts, "from", q.from());
        addPart(parts, "to", q.to());
        addPart(parts, "sortBy", q.sortBy());
        addPart(parts, "sortDir", q.sortDir());
        return String.join(",", parts);
    }

    private static void addPart(List<String> parts, String key, Object value) {
        if (value != null && !(value instanceof String text && text.isBlank())) {
            parts.add(key + "=" + value);
        }
    }
}
