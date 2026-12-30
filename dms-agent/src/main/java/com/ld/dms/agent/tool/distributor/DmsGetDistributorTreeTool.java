package com.ld.dms.agent.tool.distributor;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.distributor.api.DistributorReadFacade.DistributorTree;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分销商树只读工具：返回上级归因链与下级团队子树（手机号脱敏）。
 */
@Component
public class DmsGetDistributorTreeTool implements AiTool {

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "required": ["distributorId"],
              "properties": {
                "distributorId": {"type": "integer", "minimum": 1, "description": "分销商ID"},
                "maxRelativeDepth": {"type": "integer", "minimum": 0, "description": "下级子树最大相对层级，不传表示不限"}
              }
            }
            """;

    private final DistributorReadFacade distributorReadFacade;
    private final PiiSanitizer piiSanitizer;

    public DmsGetDistributorTreeTool(DistributorReadFacade distributorReadFacade,
                                     PiiSanitizer piiSanitizer) {
        this.distributorReadFacade = distributorReadFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_get_distributor_tree";
    }

    @Override
    public String title() {
        return "查看分销商归因与团队树";
    }

    @Override
    public String description() {
        return "只读查询指定分销商的上级归因链与下级团队子树（手机号脱敏）。";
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
        return List.of(TenantPermission.DISTRIBUTOR_READ.code());
    }

    @Override
    public boolean isVisibleTo(PrincipalContext principal) {
        return DistributorToolSupport.isAllowed(principal);
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        long tenantId = DistributorToolSupport.tenantId(context);
        long distributorId = DistributorToolSupport.requirePositiveLong(arguments, "distributorId");
        Integer maxRelativeDepth = DistributorToolSupport.optionalNonNegativeInt(arguments, "maxRelativeDepth");
        DistributorTree tree = distributorReadFacade.getDistributorTree(tenantId, distributorId, maxRelativeDepth);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("attributionChain", tree.attributionChain());
        data.put("subtree", tree.subtree());
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }
}
