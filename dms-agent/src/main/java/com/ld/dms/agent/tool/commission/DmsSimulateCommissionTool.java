package com.ld.dms.agent.tool.commission;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.commission.api.CommissionQueryFacade;
import com.ld.dms.commission.application.rule.SimulateCommissionCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionResult;
import com.ld.dms.commission.domain.AttributionChainNode;
import com.ld.dms.commission.domain.CommissionLine;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分润纯内存试算：复用 CommissionQueryFacade.simulate，不落库、不发事件、零副作用。
 */
@Component
public class DmsSimulateCommissionTool implements AiTool {

    private static final String AUTHORITY = TenantPermission.COMMISSION_RULE_READ.code();

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "ruleId": {"type": "integer", "minimum": 1, "description": "待试算的分润规则 ID"},
                "externalSkuId": {"type": "string", "description": "外部商品 SKU 标识，用于匹配 SKU 覆盖规则"},
                "externalCategoryId": {"type": "string", "description": "外部类目标识，用于匹配类目覆盖规则"},
                "quantity": {"type": "integer", "minimum": 1, "description": "订单行数量，默认 1"},
                "commissionableAmountCents": {"type": "integer", "minimum": 0,
                  "description": "分润基数（分），即订单行实付金额（不含运费）"},
                "selfPurchase": {"type": "boolean", "description": "是否自购返佣场景，默认 false"},
                "attributionChain": {
                  "type": "array",
                  "description": "模拟归因链：从直接归因分销商向上的层级节点",
                  "items": {
                    "type": "object",
                    "properties": {
                      "distributorId": {"type": "integer", "minimum": 1},
                      "tierLevel": {"type": "integer", "minimum": 1, "description": "快照等级序号"}
                    },
                    "required": ["distributorId", "tierLevel"]
                  }
                }
              },
              "required": ["ruleId", "commissionableAmountCents"]
            }
            """;

    private final CommissionQueryFacade commissionQueryFacade;
    private final PiiSanitizer sanitizer;

    public DmsSimulateCommissionTool(CommissionQueryFacade commissionQueryFacade, PiiSanitizer sanitizer) {
        this.commissionQueryFacade = commissionQueryFacade;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "dms_simulate_commission";
    }

    @Override
    public String title() {
        return "分润规则纯内存试算";
    }

    @Override
    public String description() {
        return "按指定分润规则在内存中模拟多级比例/等级极差分润分配（支持 SKU/类目覆盖与自购开关），"
                + "不落库、不发事件、零副作用；金额单位为分。";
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
        Long ruleId = CommissionToolSupport.optionalLong(arguments, "ruleId");
        if (ruleId == null) {
            throw AiException.badRequest("ruleId is required");
        }
        String externalSkuId = CommissionToolSupport.stringArg(arguments, "externalSkuId");
        String externalCategoryId = CommissionToolSupport.stringArg(arguments, "externalCategoryId");
        int quantity = CommissionToolSupport.intArgOrDefault(arguments, "quantity", 1);
        long commissionableAmountCents = CommissionToolSupport.requireNonNegativeLong(
                arguments, "commissionableAmountCents");
        boolean selfPurchase = Boolean.TRUE.equals(CommissionToolSupport.optionalBoolean(arguments, "selfPurchase"));
        List<AttributionChainNode> chain = attributionChain(
                arguments == null ? null : arguments.get("attributionChain"));
        SimulateCommissionCommand command = new SimulateCommissionCommand(
                externalSkuId, externalCategoryId, quantity, commissionableAmountCents, selfPurchase, chain);
        SimulateCommissionResult result = commissionQueryFacade.simulate(tenantId, ruleId, command);
        List<Map<String, Object>> lines = new ArrayList<>();
        if (result != null) {
            for (CommissionLine line : result.lines()) {
                lines.add(toLine(line));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ruleId", ruleId);
        data.put("amountUnit", "CENT");
        data.put("lines", lines);
        data.put("totalCommissionCents", result == null ? 0L : result.totalCommission().cents());
        return ToolExecutionResult.ok(sanitizer.sanitizeMap(data));
    }

    private List<AttributionChainNode> attributionChain(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> items)) {
            throw AiException.badRequest("attributionChain must be an array");
        }
        List<AttributionChainNode> chain = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> node)) {
                throw AiException.badRequest("attributionChain items must be objects");
            }
            Object distributorId = node.get("distributorId");
            Object tierLevel = node.get("tierLevel");
            if (distributorId == null || tierLevel == null) {
                throw AiException.badRequest("attributionChain items require distributorId and tierLevel");
            }
            chain.add(new AttributionChainNode(
                    CommissionToolSupport.positiveLong(distributorId, "attributionChain.distributorId"),
                    CommissionToolSupport.positiveInt(tierLevel, "attributionChain.tierLevel")));
        }
        return chain;
    }

    private Map<String, Object> toLine(CommissionLine line) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("beneficiaryDistributorId", line.beneficiaryDistributorId());
        row.put("commissionType", CommissionToolSupport.name(line.commissionType()));
        row.put("depthLevel", line.depthLevel());
        row.put("calculationMode", CommissionToolSupport.name(line.calculationMode()));
        row.put("commissionableAmountCents",
                line.commissionableAmount() == null ? 0L : line.commissionableAmount().cents());
        row.put("rateBps", line.rateBps() == null ? 0 : line.rateBps().value());
        row.put("commissionAmountCents",
                line.commissionAmount() == null ? 0L : line.commissionAmount().cents());
        return row;
    }
}
