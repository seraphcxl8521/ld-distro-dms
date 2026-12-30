package com.ld.dms.agent.tool.settlement;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.settlement.api.SettlementOverviewStats;
import com.ld.dms.settlement.api.SettlementQueryFacade;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.WithdrawalStatus;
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
 * 提现申请与打款执行单只读排查：按 recordType 分派，收款信息强制脱敏并附带概览计数。
 */
@Component
public class DmsSearchWithdrawalsAndPayoutsTool implements AiTool {

    private static final String AUTHORITY = TenantPermission.SETTLEMENT_READ.code();
    private static final String WITHDRAWAL = "WITHDRAWAL";
    private static final String PAYOUT = "PAYOUT";

    private static final Set<String> WITHDRAWAL_TIME_FIELDS = Set.of("createdAt", "reviewedAt", "paidAt", "terminatedAt");
    private static final Set<String> WITHDRAWAL_SORT_FIELDS = Set.of(
            "createdAt", "reviewedAt", "paidAt", "terminatedAt", "withdrawNo", "distributorId",
            "applyAmount", "feeAmount", "actualAmount", "payoutChannel", "payeeInfoMasked", "status");
    private static final Set<String> PAYOUT_TIME_FIELDS = Set.of("createdAt", "paidAt", "failedAt");
    private static final Set<String> PAYOUT_SORT_FIELDS = Set.of(
            "createdAt", "paidAt", "failedAt", "payoutNo", "withdrawalId", "attemptNo", "payoutChannel",
            "amount", "channelTradeNo", "status", "failMessage", "nextQueryAt");

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "recordType": {"type": "string", "enum": ["WITHDRAWAL", "PAYOUT"],
                  "description": "数据种类：WITHDRAWAL=提现申请（默认），PAYOUT=打款执行单"},
                "distributorId": {"type": "integer", "minimum": 1, "description": "分销商 ID（仅 WITHDRAWAL）"},
                "withdrawNo": {"type": "string", "description": "提现申请单号模糊匹配（仅 WITHDRAWAL）"},
                "withdrawalId": {"type": "integer", "minimum": 1, "description": "提现申请 ID（仅 PAYOUT）"},
                "payoutNo": {"type": "string", "description": "打款执行单号模糊匹配（仅 PAYOUT）"},
                "channelTradeNo": {"type": "string", "description": "渠道交易号模糊匹配（仅 PAYOUT）"},
                "payoutChannel": {"type": "string", "enum": ["WECHAT", "ALIPAY", "BANK"], "description": "打款通道"},
                "status": {"type": "string",
                  "enum": ["PENDING_REVIEW", "APPROVED", "REJECTED", "PAYING", "PAID", "PAY_FAILED", "TERMINATED", "INIT"],
                  "description": "状态：WITHDRAWAL 支持 PENDING_REVIEW/APPROVED/REJECTED/PAYING/PAID/PAY_FAILED/TERMINATED；PAYOUT 支持 INIT/PAYING/PAID/PAY_FAILED"},
                "timeField": {"type": "string",
                  "description": "时间过滤字段：WITHDRAWAL 支持 createdAt/reviewedAt/paidAt/terminatedAt，PAYOUT 支持 createdAt/paidAt/failedAt；时间窗左闭右开 [from, to)"},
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

    private final SettlementQueryFacade settlementQueryFacade;
    private final PiiSanitizer sanitizer;

    public DmsSearchWithdrawalsAndPayoutsTool(SettlementQueryFacade settlementQueryFacade, PiiSanitizer sanitizer) {
        this.settlementQueryFacade = settlementQueryFacade;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "dms_search_withdrawals_and_payouts";
    }

    @Override
    public String title() {
        return "提现申请与打款执行单排查";
    }

    @Override
    public String description() {
        return "按 recordType 分页检索：WITHDRAWAL=提现申请（审批/打款状态、金额、脱敏收款信息 payeeInfoMasked），"
                + "PAYOUT=打款执行单（含 PAY_FAILED 失败单与滞留 PAYING 单的失败原因与下次查单时间）；"
                + "响应附带 overview 概览计数（待审批提现数、失败打款单数、滞留 PAYING 打款单数）；"
                + "收款信息仅返回脱敏字段，金额单位为分，默认 20 条，最多 50 条。";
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
        String recordType = recordType(arguments);
        LocalDateTime from = SettlementToolSupport.optionalDateTime(arguments, "from");
        LocalDateTime to = SettlementToolSupport.optionalDateTime(arguments, "to");
        SettlementToolSupport.validateRange(from, to);
        PayoutChannel payoutChannel = SettlementToolSupport.optionalEnum(
                arguments, "payoutChannel", PayoutChannel.class);
        String timeField = SettlementToolSupport.stringArg(arguments, "timeField");
        String sortBy = SettlementToolSupport.stringArg(arguments, "sortBy");
        String sortDir = SettlementToolSupport.normalizeSortDir(SettlementToolSupport.stringArg(arguments, "sortDir"));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("recordType", recordType);
        data.put("amountUnit", "CENT");
        if (WITHDRAWAL.equals(recordType)) {
            rejectUnsupported(arguments, recordType, "withdrawalId", "payoutNo", "channelTradeNo");
            Long distributorId = SettlementToolSupport.optionalLong(arguments, "distributorId");
            WithdrawalStatus status = SettlementToolSupport.optionalEnum(
                    arguments, "status", WithdrawalStatus.class);
            String withdrawNo = SettlementToolSupport.stringArg(arguments, "withdrawNo");
            SettlementToolSupport.validateAllowed(timeField, "timeField", WITHDRAWAL_TIME_FIELDS);
            SettlementToolSupport.validateAllowed(sortBy, "sortBy", WITHDRAWAL_SORT_FIELDS);
            TenantWithdrawalListQuery query = new TenantWithdrawalListQuery(distributorId, status, payoutChannel,
                    withdrawNo, timeField, from, to, sortBy, sortDir, page.page(), page.size());
            PageResult<WithdrawalSummaryView> result = settlementQueryFacade.pageWithdrawals(tenantId, query);
            List<Map<String, Object>> items = new ArrayList<>();
            if (result != null) {
                for (WithdrawalSummaryView view : result.items()) {
                    items.add(toWithdrawal(view));
                }
            }
            putPage(data, items, result == null ? 0L : result.total(),
                    result == null ? page.page() : result.pageNo(),
                    result == null ? page.size() : result.pageSize());
        } else {
            rejectUnsupported(arguments, recordType, "distributorId", "withdrawNo");
            Long withdrawalId = SettlementToolSupport.optionalLong(arguments, "withdrawalId");
            PayoutOrderStatus status = SettlementToolSupport.optionalEnum(
                    arguments, "status", PayoutOrderStatus.class);
            String payoutNo = SettlementToolSupport.stringArg(arguments, "payoutNo");
            String channelTradeNo = SettlementToolSupport.stringArg(arguments, "channelTradeNo");
            SettlementToolSupport.validateAllowed(timeField, "timeField", PAYOUT_TIME_FIELDS);
            SettlementToolSupport.validateAllowed(sortBy, "sortBy", PAYOUT_SORT_FIELDS);
            TenantPayoutListQuery query = new TenantPayoutListQuery(payoutNo, withdrawalId, payoutChannel, status,
                    channelTradeNo, timeField, from, to, sortBy, sortDir, page.page(), page.size());
            PageResult<PayoutOrderView> result = settlementQueryFacade.pagePayouts(tenantId, query);
            List<Map<String, Object>> items = new ArrayList<>();
            if (result != null) {
                for (PayoutOrderView view : result.items()) {
                    items.add(toPayout(view));
                }
            }
            putPage(data, items, result == null ? 0L : result.total(),
                    result == null ? page.page() : result.pageNo(),
                    result == null ? page.size() : result.pageSize());
        }
        data.put("overview", overview(tenantId));
        return ToolExecutionResult.ok(sanitizer.sanitizeMap(data));
    }

    private static String recordType(Map<String, Object> arguments) {
        String raw = SettlementToolSupport.stringArg(arguments, "recordType");
        String value = raw == null ? WITHDRAWAL : raw.toUpperCase(Locale.ROOT);
        if (!WITHDRAWAL.equals(value) && !PAYOUT.equals(value)) {
            throw AiException.badRequest("recordType must be WITHDRAWAL or PAYOUT");
        }
        return value;
    }

    private static void rejectUnsupported(Map<String, Object> arguments, String recordType, String... keys) {
        for (String key : keys) {
            if (SettlementToolSupport.stringArg(arguments, key) != null) {
                throw AiException.badRequest(key + " is not supported for recordType " + recordType);
            }
        }
    }

    private static void putPage(Map<String, Object> data, List<Map<String, Object>> items,
                                long total, int page, int size) {
        data.put("items", items);
        data.put("total", total);
        data.put("page", page);
        data.put("size", size);
    }

    private Map<String, Object> overview(long tenantId) {
        SettlementOverviewStats stats = settlementQueryFacade.getOverviewStats(tenantId);
        Map<String, Object> overview = new LinkedHashMap<>();
        if (stats != null) {
            overview.put("pendingWithdrawCount", stats.pendingWithdrawCount());
            overview.put("failedPayoutCount", stats.failedPayoutCount());
            overview.put("stuckPayingPayoutCount", stats.stuckPayingPayoutCount());
        }
        return overview;
    }

    private static Map<String, Object> toWithdrawal(WithdrawalSummaryView view) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("withdrawalId", view.id());
        row.put("withdrawNo", view.withdrawNo());
        row.put("distributorId", view.distributorId());
        row.put("accountId", view.accountId());
        row.put("applyAmountCents", view.applyAmount());
        row.put("feeAmountCents", view.feeAmount());
        row.put("actualAmountCents", view.actualAmount());
        row.put("payoutChannel", SettlementToolSupport.name(view.payoutChannel()));
        row.put("payeeInfoMasked", view.payeeInfoMasked());
        row.put("status", SettlementToolSupport.name(view.status()));
        row.put("reviewerId", view.reviewerId());
        row.put("reviewedAt", SettlementToolSupport.formatDateTime(view.reviewedAt()));
        row.put("paidAt", SettlementToolSupport.formatDateTime(view.paidAt()));
        row.put("terminatedAt", SettlementToolSupport.formatDateTime(view.terminatedAt()));
        row.put("rejectOrTerminateReason", view.rejectOrTerminateReason());
        row.put("createdAt", SettlementToolSupport.formatDateTime(view.createdAt()));
        row.put("updatedAt", SettlementToolSupport.formatDateTime(view.updatedAt()));
        return row;
    }

    private static Map<String, Object> toPayout(PayoutOrderView view) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("payoutId", view.id());
        row.put("payoutNo", view.payoutNo());
        row.put("withdrawalId", view.withdrawalId());
        row.put("attemptNo", view.attemptNo());
        row.put("payoutChannel", SettlementToolSupport.name(view.payoutChannel()));
        row.put("amountCents", view.amount());
        row.put("channelTradeNo", view.channelTradeNo());
        row.put("status", SettlementToolSupport.name(view.status()));
        row.put("failCode", view.failCode());
        row.put("failMessage", view.failMessage());
        row.put("nextQueryAt", SettlementToolSupport.formatDateTime(view.nextQueryAt()));
        row.put("paidAt", SettlementToolSupport.formatDateTime(view.paidAt()));
        row.put("failedAt", SettlementToolSupport.formatDateTime(view.failedAt()));
        row.put("createdAt", SettlementToolSupport.formatDateTime(view.createdAt()));
        return row;
    }
}
