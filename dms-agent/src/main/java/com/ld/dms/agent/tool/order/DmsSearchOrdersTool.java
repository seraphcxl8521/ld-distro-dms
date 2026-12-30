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
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class DmsSearchOrdersTool implements AiTool {

    private final OrderQueryFacade orderQueryFacade;
    private final PiiSanitizer piiSanitizer;

    public DmsSearchOrdersTool(OrderQueryFacade orderQueryFacade, PiiSanitizer piiSanitizer) {
        this.orderQueryFacade = orderQueryFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_search_orders";
    }

    @Override
    public String title() {
        return "检索分销订单";
    }

    @Override
    public String description() {
        return "按订单状态、结算挂起状态、创建时间窗 [from, to) 或分销商分页检索分销订单摘要（默认 20 条，最多 50 条），只读且不含买家标识。";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {"type":"object","properties":{
                  "orderStatus":{"type":"string","enum":["PAID","SHIPPED","RECEIVED","SETTLED","CLOSED"]},
                  "settlementHold":{"type":"boolean"},
                  "distributorId":{"type":"integer"},
                  "from":{"type":"string","description":"创建时间下界（含），ISO-8601"},
                  "to":{"type":"string","description":"创建时间上界（不含），ISO-8601"},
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
        OrderQueryFacade.OrderSearchQuery query = new OrderQueryFacade.OrderSearchQuery(
                OrderToolSupport.optionalEnum(arguments, "orderStatus", OrderStatus.class),
                OrderToolSupport.optionalBoolean(arguments, "settlementHold"),
                OrderToolSupport.optionalLong(arguments, "distributorId"),
                OrderToolSupport.optionalDateTime(arguments, "from"),
                OrderToolSupport.optionalDateTime(arguments, "to"),
                page.page(),
                page.size());
        PageResult<OrderQueryFacade.OrderSummary> result =
                OrderToolSupport.callFacade(() -> orderQueryFacade.searchOrders(tenantId, query));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", result.items());
        data.put("total", result.total());
        data.put("pageNo", result.pageNo());
        data.put("pageSize", result.pageSize());
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }
}
