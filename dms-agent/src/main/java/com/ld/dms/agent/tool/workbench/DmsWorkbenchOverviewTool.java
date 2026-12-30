package com.ld.dms.agent.tool.workbench;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.settlement.api.SettlementOverviewStats;
import com.ld.dms.settlement.api.SettlementQueryFacade;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 工作台概览只读工具：按当前 RBAC 权限与授权业务域双重裁剪，逐域汇总待办计数，无权或未授权域的分项自动省略。
 */
@Component
public class DmsWorkbenchOverviewTool implements AiTool {

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {}
            }
            """;

    private final DistributorReadFacade distributorReadFacade;
    private final OrderQueryFacade orderQueryFacade;
    private final SettlementQueryFacade settlementQueryFacade;
    private final PiiSanitizer piiSanitizer;

    public DmsWorkbenchOverviewTool(DistributorReadFacade distributorReadFacade,
                                    OrderQueryFacade orderQueryFacade,
                                    SettlementQueryFacade settlementQueryFacade,
                                    PiiSanitizer piiSanitizer) {
        this.distributorReadFacade = distributorReadFacade;
        this.orderQueryFacade = orderQueryFacade;
        this.settlementQueryFacade = settlementQueryFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_workbench_overview";
    }

    @Override
    public String title() {
        return "工作台待办概览";
    }

    @Override
    public String description() {
        return "按当前权限与授权业务域只读汇总待审分销商、处理中逆向单、结算挂起订单、欠款账户、待审提现、"
                + "失败与滞留打款单计数；无权或未授权域的分项自动省略。";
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
    public boolean isVisibleTo(PrincipalContext principal) {
        return canDistributor(principal) || canOrder(principal) || canSettlement(principal);
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        PrincipalContext principal = context == null ? null : context.principal();
        if (!isVisibleTo(principal)) {
            throw AiException.forbidden("No authorized domain for workbench overview");
        }
        long tenantId = parseTenantId(principal.tenantId());
        if (tenantId <= 0) {
            throw AiException.unauthorized("Missing tenant in agent principal");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        if (canDistributor(principal)) {
            data.put("pendingDistributorCount", distributorReadFacade.countPendingDistributors(tenantId));
        }
        if (canOrder(principal)) {
            data.put("processingReverseOrderCount", orderQueryFacade.countProcessingReverseOrders(tenantId));
            data.put("settlementHoldOrderCount", orderQueryFacade.countSettlementHoldOrders(tenantId));
        }
        if (canSettlement(principal)) {
            SettlementOverviewStats stats = settlementQueryFacade.getOverviewStats(tenantId);
            data.put("arrearsAccountCount", stats.arrearsAccountCount());
            data.put("pendingWithdrawCount", stats.pendingWithdrawCount());
            data.put("failedPayoutCount", stats.failedPayoutCount());
            data.put("stuckPayingPayoutCount", stats.stuckPayingPayoutCount());
        }
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }

    private static boolean canDistributor(PrincipalContext principal) {
        return can(principal, DmsAgentDomains.DISTRIBUTOR, TenantPermission.DISTRIBUTOR_READ.code());
    }

    private static boolean canOrder(PrincipalContext principal) {
        return can(principal, DmsAgentDomains.ORDER, TenantPermission.ORDER_READ.code());
    }

    private static boolean canSettlement(PrincipalContext principal) {
        return can(principal, DmsAgentDomains.SETTLEMENT, TenantPermission.SETTLEMENT_READ.code());
    }

    private static boolean can(PrincipalContext principal, String domain, String authority) {
        return principal != null
                && principal.hasAuthority(authority)
                && principal.scopeValues(DmsAgentDomains.DIMENSION).contains(domain);
    }

    private static long parseTenantId(String value) {
        if (value == null || value.isBlank()) {
            return -1L;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }
}
