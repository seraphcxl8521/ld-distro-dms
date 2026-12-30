package com.ld.dms.agent.tool.order;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class DmsSearchReverseOrdersTool implements AiTool {

    private final OrderQueryFacade orderQueryFacade;
    private final PiiSanitizer piiSanitizer;

    public DmsSearchReverseOrdersTool(OrderQueryFacade orderQueryFacade, PiiSanitizer piiSanitizer) {
        this.orderQueryFacade = orderQueryFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_search_reverse_orders";
    }

    @Override
    public String title() {
        return "检索逆向售后单";
    }

    @Override
    public String description() {
        return "分页检索逆向售后单及关联原单摘要（原单号、原单状态、是否挂起结算、预计结算时间），单独突出 PROCESSING 处理中逆向单导致的结算挂起阻塞项（默认 20 条，最多 50 条）。";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {"type":"object","properties":{
                  "status":{"type":"string","enum":["PROCESSING","REFUNDED","CLOSED"]},
                  "orderId":{"type":"integer","minimum":1},
                  "from":{"type":"string","description":"逆向单创建时间下界（含），ISO-8601"},
                  "to":{"type":"string","description":"逆向单创建时间上界（不含），ISO-8601"},
                  "page":{"type":"integer","minimum":1},
                  "size":{"type":"integer","minimum":1,"maximum":50}
                }}
                """;
    }

    @Override
    public List<String> requiredAuthorities() {
        return List.of(TenantPermission.ORDER_READ.code());
    }

    @Override
    public boolean isVisibleTo(PrincipalContext principal) {
        return AiTool.super.isVisibleTo(principal)
                && OrderToolSupport.domainGranted(principal, DmsAgentDomains.ORDER);
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        PrincipalContext principal = OrderToolSupport.requirePrincipal(context);
        long tenantId = OrderToolSupport.tenantId(principal);
        PaginationGuard.Page page = PaginationGuard.resolve(arguments);
        OrderQueryFacade.ReverseOrderSearchQuery query = new OrderQueryFacade.ReverseOrderSearchQuery(
                OrderToolSupport.optionalEnum(arguments, "status", ReverseOrderStatus.class),
                OrderToolSupport.optionalLong(arguments, "orderId"),
                OrderToolSupport.optionalDateTime(arguments, "from"),
                OrderToolSupport.optionalDateTime(arguments, "to"),
                page.page(),
                page.size());
        PageResult<OrderQueryFacade.ReverseOrderSummary> result =
                OrderToolSupport.callFacade(() -> orderQueryFacade.searchReverseOrders(tenantId, query));
        List<OrderQueryFacade.ReverseOrderSummary> blockers = result.items().stream()
                .filter(item -> item.status() == ReverseOrderStatus.PROCESSING)
                .toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", result.items());
        data.put("total", result.total());
        data.put("pageNo", result.pageNo());
        data.put("pageSize", result.pageSize());
        data.put("processingCount", blockers.size());
        data.put("processingBlockers", blockers);
        data.put("blockingNote", blockers.isEmpty() ? null
                : "当前页有 " + blockers.size() + " 笔 PROCESSING 逆向单正在挂起原单结算，需跟进退款处理进度");
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }
}
