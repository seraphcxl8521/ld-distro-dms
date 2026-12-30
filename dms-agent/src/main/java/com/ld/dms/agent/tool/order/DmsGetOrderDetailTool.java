package com.ld.dms.agent.tool.order;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.order.api.OrderQueryFacade;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class DmsGetOrderDetailTool implements AiTool {

    private final OrderQueryFacade orderQueryFacade;
    private final PiiSanitizer piiSanitizer;

    public DmsGetOrderDetailTool(OrderQueryFacade orderQueryFacade, PiiSanitizer piiSanitizer) {
        this.orderQueryFacade = orderQueryFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_get_order_detail";
    }

    @Override
    public String title() {
        return "查询分销订单详情";
    }

    @Override
    public String description() {
        return "按订单 ID 查询单笔分销订单详情：返回订单行、下单时刻固化的归因快照、预计结算时间与关联逆向单，只读且不含买家标识。";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {"type":"object","properties":{
                  "orderId":{"type":"integer","minimum":1}
                },"required":["orderId"]}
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
        Long orderId = OrderToolSupport.optionalLong(arguments, "orderId");
        if (orderId == null) {
            throw AiException.badRequest("orderId is required");
        }
        OrderQueryFacade.OrderDetail detail =
                OrderToolSupport.callFacade(() -> orderQueryFacade.getOrderDetail(tenantId, orderId));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("order", detail.order());
        data.put("expectedSettleAt", detail.order() == null ? null : detail.order().expectedSettleAt());
        data.put("items", detail.items());
        data.put("attributionSnapshot", detail.attributionSnapshot());
        data.put("reverseOrders", detail.reverseOrders());
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }
}
