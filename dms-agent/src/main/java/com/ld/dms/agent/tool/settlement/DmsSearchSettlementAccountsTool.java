package com.ld.dms.agent.tool.settlement;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.settlement.api.SettlementQueryFacade;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantAccountListQuery;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 结算账户只读检索：四桶余额/待抵扣欠款/止付状态，金额单位为分。
 */
@Component
public class DmsSearchSettlementAccountsTool implements AiTool {

    private static final String AUTHORITY = TenantPermission.SETTLEMENT_READ.code();

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "distributorId": {"type": "integer", "minimum": 1, "description": "分销商 ID"},
                "status": {"type": "string", "enum": ["NORMAL", "FROZEN"],
                  "description": "账户止付状态：NORMAL=正常，FROZEN=止付"},
                "hasArrears": {"type": "boolean", "description": "是否存在待抵扣欠款：true=有欠款，false=无欠款"},
                "page": {"type": "integer", "minimum": 1, "description": "页码，默认 1"},
                "size": {"type": "integer", "minimum": 1, "maximum": 50,
                         "description": "每页条数，默认 20，最大 50"}
              }
            }
            """;

    private final SettlementQueryFacade settlementQueryFacade;
    private final PiiSanitizer sanitizer;

    public DmsSearchSettlementAccountsTool(SettlementQueryFacade settlementQueryFacade, PiiSanitizer sanitizer) {
        this.settlementQueryFacade = settlementQueryFacade;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "dms_search_settlement_accounts";
    }

    @Override
    public String title() {
        return "结算账户四桶余额与欠款排查";
    }

    @Override
    public String description() {
        return "分页检索分销商结算账户并输出四桶金额（单位均为分）：frozenAmountCents 冻结余额、"
                + "withdrawableAmountCents 可提现余额、pendingWithdrawAmountCents 提现中金额、"
                + "arrearsAmountCents 待抵扣欠款（正数表示存在欠款，欠款未抵扣前禁止提现）；"
                + "status=FROZEN 表示账户止付；可按分销商、止付状态、是否有欠款筛选，默认 20 条，最多 50 条。";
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
        return SettlementToolSupport.isVisible(principal, AUTHORITY);
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        SettlementToolSupport.requireAllowed(context, AUTHORITY);
        long tenantId = SettlementToolSupport.requireTenantId(context);
        PaginationGuard.Page page = PaginationGuard.resolve(arguments);
        Long distributorId = SettlementToolSupport.optionalLong(arguments, "distributorId");
        SettlementAccountStatus status = SettlementToolSupport.optionalEnum(
                arguments, "status", SettlementAccountStatus.class);
        Boolean hasArrears = SettlementToolSupport.optionalBoolean(arguments, "hasArrears");
        TenantAccountListQuery query = new TenantAccountListQuery(
                distributorId, status, hasArrears, page.page(), page.size());
        PageResult<SettlementAccountView> result = settlementQueryFacade.pageAccounts(tenantId, query);
        List<Map<String, Object>> items = new ArrayList<>();
        if (result != null) {
            for (SettlementAccountView view : result.items()) {
                items.add(toAccount(view));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("amountUnit", "CENT");
        data.put("items", items);
        data.put("total", result == null ? 0L : result.total());
        data.put("page", result == null ? page.page() : result.pageNo());
        data.put("size", result == null ? page.size() : result.pageSize());
        return ToolExecutionResult.ok(sanitizer.sanitizeMap(data));
    }

    private static Map<String, Object> toAccount(SettlementAccountView view) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("accountId", view.accountId());
        row.put("distributorId", view.distributorId());
        row.put("frozenAmountCents", view.frozenAmount());
        row.put("withdrawableAmountCents", view.withdrawableAmount());
        row.put("pendingWithdrawAmountCents", view.pendingWithdrawAmount());
        row.put("arrearsAmountCents", view.arrearsAmount());
        row.put("hasArrears", view.arrearsAmount() > 0);
        row.put("status", SettlementToolSupport.name(view.status()));
        row.put("updatedAt", SettlementToolSupport.formatDateTime(view.updatedAt()));
        return row;
    }
}
