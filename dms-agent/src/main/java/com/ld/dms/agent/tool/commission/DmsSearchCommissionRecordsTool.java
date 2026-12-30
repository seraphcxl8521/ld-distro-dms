package com.ld.dms.agent.tool.commission;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.commission.api.CommissionQueryFacade;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 分润明细与冲正流水只读检索：按 recordType 分派正向分润明细或冲正流水，分页默认 20、上限 50。
 */
@Component
public class DmsSearchCommissionRecordsTool implements AiTool {

    private static final String AUTHORITY = TenantPermission.COMMISSION_RECORD_READ.code();
    private static final String RECORD = "RECORD";
    private static final String REVERSAL = "REVERSAL";

    private static final Set<String> RECORD_TIME_FIELDS = Set.of("createdAt", "settledAt", "reversedAt");
    private static final Set<String> RECORD_SORT_FIELDS = Set.of(
            "createdAt", "orderId", "orderItemId", "beneficiaryDistributorId", "commissionType",
            "depthLevel", "commissionableAmount", "rateBps", "commissionAmount", "reversedAmount",
            "status", "settledAt", "reversedAt", "updatedAt", "id");
    private static final Set<String> REVERSAL_TIME_FIELDS = Set.of("createdAt");
    private static final Set<String> REVERSAL_SORT_FIELDS = Set.of(
            "createdAt", "reverseOrderId", "orderId", "orderItemId", "commissionRecordId",
            "beneficiaryDistributorId", "reversalAmount", "sourceStatus", "updatedAt", "id");

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "recordType": {"type": "string", "enum": ["RECORD", "REVERSAL"],
                  "description": "数据种类：RECORD=正向分润明细（默认），REVERSAL=分润冲正流水"},
                "orderId": {"type": "integer", "minimum": 1, "description": "分销订单 ID"},
                "reverseOrderId": {"type": "integer", "minimum": 1, "description": "逆向订单 ID（仅 REVERSAL）"},
                "beneficiaryDistributorId": {"type": "integer", "minimum": 1, "description": "受益人分销商 ID"},
                "status": {"type": "string", "enum": ["PENDING", "SETTLED", "FULLY_REVERSED"],
                  "description": "分润状态（仅 RECORD）"},
                "commissionType": {"type": "string", "enum": ["DIRECT", "INDIRECT", "TIER_DIFF"],
                  "description": "分润类型（仅 RECORD）"},
                "timeField": {"type": "string",
                  "description": "时间过滤字段：RECORD 支持 createdAt/settledAt/reversedAt，REVERSAL 仅 createdAt；时间窗左闭右开 [from, to)"},
                "from": {"type": "string", "description": "起始时间（含），ISO-8601 本地时间，如 2026-12-01T00:00:00"},
                "to": {"type": "string", "description": "结束时间（不含），ISO-8601 本地时间"},
                "sortBy": {"type": "string", "description": "排序字段，缺省 createdAt"},
                "sortDir": {"type": "string", "enum": ["ASC", "DESC"], "description": "排序方向，缺省 DESC"},
                "page": {"type": "integer", "minimum": 1, "description": "页码，默认 1"},
                "size": {"type": "integer", "minimum": 1, "maximum": 50,
                         "description": "每页条数，默认 20，最大 50"}
              }
            }
            """;

    private final CommissionQueryFacade commissionQueryFacade;
    private final PiiSanitizer sanitizer;

    public DmsSearchCommissionRecordsTool(CommissionQueryFacade commissionQueryFacade, PiiSanitizer sanitizer) {
        this.commissionQueryFacade = commissionQueryFacade;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "dms_search_commission_records";
    }

    @Override
    public String title() {
        return "分润明细与冲正流水检索";
    }

    @Override
    public String description() {
        return "按订单、分销商、状态、类型与时间窗分页检索正向分润明细或分润冲正流水（金额单位为分）；"
                + "默认 20 条，最多 50 条。";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return INPUT_SCHEMA;
    }

    @Override
    public List<String> requiredAuthorities() {
        return List.of(AUTHORITY);
    }

    @Override
    public boolean isVisibleTo(PrincipalContext principal) {
        return CommissionToolSupport.isVisible(principal, AUTHORITY);
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        CommissionToolSupport.requireAllowed(context, AUTHORITY);
        long tenantId = CommissionToolSupport.requireTenantId(context);
        PaginationGuard.Page page = PaginationGuard.resolve(arguments);
        String recordType = recordType(arguments);
        Long orderId = CommissionToolSupport.optionalLong(arguments, "orderId");
        Long beneficiaryDistributorId = CommissionToolSupport.optionalLong(arguments, "beneficiaryDistributorId");
        LocalDateTime from = CommissionToolSupport.optionalDateTime(arguments, "from");
        LocalDateTime to = CommissionToolSupport.optionalDateTime(arguments, "to");
        CommissionToolSupport.validateRange(from, to);
        String timeField = CommissionToolSupport.stringArg(arguments, "timeField");
        String sortBy = CommissionToolSupport.stringArg(arguments, "sortBy");
        String sortDir = CommissionToolSupport.normalizeSortDir(CommissionToolSupport.stringArg(arguments, "sortDir"));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("recordType", recordType);
        data.put("amountUnit", "CENT");
        if (RECORD.equals(recordType)) {
            if (CommissionToolSupport.stringArg(arguments, "reverseOrderId") != null) {
                throw AiException.badRequest("reverseOrderId is only supported for recordType REVERSAL");
            }
            CommissionStatus status = CommissionToolSupport.optionalEnum(arguments, "status", CommissionStatus.class);
            CommissionType commissionType = CommissionToolSupport.optionalEnum(
                    arguments, "commissionType", CommissionType.class);
            CommissionToolSupport.validateAllowed(timeField, "timeField", RECORD_TIME_FIELDS);
            CommissionToolSupport.validateAllowed(sortBy, "sortBy", RECORD_SORT_FIELDS);
            CommissionRecordQuery query = new CommissionRecordQuery(orderId, beneficiaryDistributorId,
                    status, commissionType, timeField, from, to, page.page(), page.size(), sortBy, sortDir);
            PageResult<CommissionRecordView> result = commissionQueryFacade.pageRecords(tenantId, query);
            List<Map<String, Object>> items = new ArrayList<>();
            if (result != null) {
                for (CommissionRecordView view : result.items()) {
                    items.add(toRecord(view));
                }
            }
            putPage(data, items, result == null ? 0L : result.total(),
                    result == null ? page.page() : result.pageNo(),
                    result == null ? page.size() : result.pageSize());
        } else {
            if (CommissionToolSupport.stringArg(arguments, "status") != null) {
                throw AiException.badRequest("status filter is only supported for recordType RECORD");
            }
            if (CommissionToolSupport.stringArg(arguments, "commissionType") != null) {
                throw AiException.badRequest("commissionType is only supported for recordType RECORD");
            }
            Long reverseOrderId = CommissionToolSupport.optionalLong(arguments, "reverseOrderId");
            CommissionToolSupport.validateAllowed(timeField, "timeField", REVERSAL_TIME_FIELDS);
            CommissionToolSupport.validateAllowed(sortBy, "sortBy", REVERSAL_SORT_FIELDS);
            CommissionReversalQuery query = new CommissionReversalQuery(orderId, reverseOrderId,
                    beneficiaryDistributorId, null, timeField, from, to, page.page(), page.size(), sortBy, sortDir);
            PageResult<CommissionReversalView> result = commissionQueryFacade.pageReversals(tenantId, query);
            List<Map<String, Object>> items = new ArrayList<>();
            if (result != null) {
                for (CommissionReversalView view : result.items()) {
                    items.add(toReversal(view));
                }
            }
            putPage(data, items, result == null ? 0L : result.total(),
                    result == null ? page.page() : result.pageNo(),
                    result == null ? page.size() : result.pageSize());
        }
        return ToolExecutionResult.ok(sanitizer.sanitizeMap(data));
    }

    private static String recordType(Map<String, Object> arguments) {
        String raw = CommissionToolSupport.stringArg(arguments, "recordType");
        String value = raw == null ? RECORD : raw.toUpperCase(Locale.ROOT);
        if (!RECORD.equals(value) && !REVERSAL.equals(value)) {
            throw AiException.badRequest("recordType must be RECORD or REVERSAL");
        }
        return value;
    }

    private static void putPage(Map<String, Object> data, List<Map<String, Object>> items,
                                long total, int page, int size) {
        data.put("items", items);
        data.put("total", total);
        data.put("page", page);
        data.put("size", size);
    }

    private static Map<String, Object> toRecord(CommissionRecordView view) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("recordId", view.id());
        row.put("orderId", view.orderId());
        row.put("orderItemId", view.orderItemId());
        row.put("beneficiaryDistributorId", view.beneficiaryDistributorId());
        row.put("commissionType", CommissionToolSupport.name(view.commissionType()));
        row.put("depthLevel", view.depthLevel());
        row.put("commissionableAmountCents", view.commissionableAmount());
        row.put("rateBps", view.rateBps());
        row.put("commissionAmountCents", view.commissionAmount());
        row.put("reversedAmountCents", view.reversedAmount());
        row.put("status", CommissionToolSupport.name(view.status()));
        row.put("settledAt", CommissionToolSupport.formatDateTime(view.settledAt()));
        row.put("reversedAt", CommissionToolSupport.formatDateTime(view.reversedAt()));
        row.put("createdAt", CommissionToolSupport.formatDateTime(view.createdAt()));
        row.put("updatedAt", CommissionToolSupport.formatDateTime(view.updatedAt()));
        return row;
    }

    private static Map<String, Object> toReversal(CommissionReversalView view) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("reversalId", view.id());
        row.put("reverseOrderId", view.reverseOrderId());
        row.put("orderId", view.orderId());
        row.put("orderItemId", view.orderItemId());
        row.put("commissionRecordId", view.commissionRecordId());
        row.put("beneficiaryDistributorId", view.beneficiaryDistributorId());
        row.put("reversalAmountCents", view.reversalAmount());
        row.put("sourceStatus", CommissionToolSupport.name(view.sourceStatus()));
        row.put("createdAt", CommissionToolSupport.formatDateTime(view.createdAt()));
        row.put("updatedAt", CommissionToolSupport.formatDateTime(view.updatedAt()));
        return row;
    }
}
