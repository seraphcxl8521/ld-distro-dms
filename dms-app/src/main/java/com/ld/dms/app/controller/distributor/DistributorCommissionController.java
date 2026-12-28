package com.ld.dms.app.controller.distributor;

import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.application.query.DistributorCommissionSummaryView;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.export.ExportFormatters;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/distributor/v1/commission")
public class DistributorCommissionController {

    private static final List<String> RECORD_EXPORT_HEADERS = List.of(
            "分润明细ID", "订单ID", "订单行ID", "受益分销商ID", "分润类型", "层级深度",
            "分润基数（元）", "分润比例（%）", "分润金额（元）", "累计冲正金额（元）",
            "状态", "结算完成时间", "全额冲正时间", "生成时间");
    private static final List<String> REVERSAL_EXPORT_HEADERS = List.of(
            "冲正流水ID", "逆向订单ID", "订单ID", "订单行ID", "原分润明细ID",
            "受益分销商ID", "冲正金额（元）", "冲正来源状态", "冲正时间");

    private final CommissionQueryService commissionQueryService;
    private final CsvExportExecutor exportExecutor;

    public DistributorCommissionController(CommissionQueryService commissionQueryService,
                                           CsvExportExecutor exportExecutor) {
        this.commissionQueryService = commissionQueryService;
        this.exportExecutor = exportExecutor;
    }

    @GetMapping("/records")
    public ApiResponse<PageResult<CommissionRecordView>> listMyRecords(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) CommissionStatus status,
            @RequestParam(required = false) CommissionType commissionType,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        PageQuery page = PageQuery.of(pageNo, pageSize).validate();
        return DistributorControllerSupport.success(commissionQueryService.pageDistributorRecords(
                distributorId, new CommissionRecordQuery(orderId, distributorId, status, commissionType,
                        timeField, from, to, page.pageNo(), page.pageSize(), sortBy, sortDir)));
    }

    @GetMapping("/reversals")
    public ApiResponse<PageResult<CommissionReversalView>> listMyReversals(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Long reverseOrderId,
            @RequestParam(required = false) ReversalSourceStatus sourceStatus,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        PageQuery page = PageQuery.of(pageNo, pageSize).validate();
        return DistributorControllerSupport.success(commissionQueryService.pageDistributorReversals(
                distributorId, new CommissionReversalQuery(orderId, reverseOrderId, distributorId, sourceStatus,
                        timeField, from, to, page.pageNo(), page.pageSize(), sortBy, sortDir)));
    }

    @GetMapping("/summary")
    public ApiResponse<DistributorCommissionSummaryView> getMySummary() {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return DistributorControllerSupport.success(
                commissionQueryService.getDistributorSummary(distributorId));
    }

    @GetMapping("/records/export")
    public void exportMyRecords(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) CommissionStatus status,
            @RequestParam(required = false) CommissionType commissionType,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long tenantId = TenantContext.requireTenantId();
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        CommissionRecordQuery query = new CommissionRecordQuery(orderId, distributorId, status,
                commissionType, timeField, from, to, null, null, sortBy, sortDir);
        ExportRequestContext ctx = new ExportRequestContext(tenantId, ExportChannel.DISTRIBUTOR, distributorId,
                "COMMISSION_RECORD", "my-commission-records", recordFilterSummary(query), from, to);
        exportExecutor.export(ctx,
                () -> commissionQueryService.countDistributorRecords(distributorId, query),
                (pageNo, pageSize) ->
                        commissionQueryService.listDistributorRecordBatch(distributorId, query, pageNo, pageSize),
                RECORD_EXPORT_HEADERS, DistributorCommissionController::toRecordRow, response);
    }

    @GetMapping("/reversals/export")
    public void exportMyReversals(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Long reverseOrderId,
            @RequestParam(required = false) ReversalSourceStatus sourceStatus,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long tenantId = TenantContext.requireTenantId();
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        CommissionReversalQuery query = new CommissionReversalQuery(orderId, reverseOrderId,
                distributorId, sourceStatus, timeField, from, to, null, null, sortBy, sortDir);
        ExportRequestContext ctx = new ExportRequestContext(tenantId, ExportChannel.DISTRIBUTOR, distributorId,
                "COMMISSION_REVERSAL", "my-commission-reversals", reversalFilterSummary(query), from, to);
        exportExecutor.export(ctx,
                () -> commissionQueryService.countDistributorReversals(distributorId, query),
                (pageNo, pageSize) ->
                        commissionQueryService.listDistributorReversalBatch(distributorId, query, pageNo, pageSize),
                REVERSAL_EXPORT_HEADERS, DistributorCommissionController::toReversalRow, response);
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
