package com.ld.dms.agent.tool.distributor;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分销商详情只读工具：返回脱敏详情卡片、等级变更日志与移线历史。
 */
@Component
public class DmsGetDistributorDetailTool implements AiTool {

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "required": ["distributorId"],
              "properties": {
                "distributorId": {"type": "integer", "minimum": 1, "description": "分销商ID"}
              }
            }
            """;

    private final DistributorReadFacade distributorReadFacade;
    private final PiiSanitizer piiSanitizer;

    public DmsGetDistributorDetailTool(DistributorReadFacade distributorReadFacade,
                                       PiiSanitizer piiSanitizer) {
        this.distributorReadFacade = distributorReadFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_get_distributor_detail";
    }

    @Override
    public String title() {
        return "查看分销商详情";
    }

    @Override
    public String description() {
        return "只读查询指定分销商脱敏详情，并附带等级变更日志与移线历史（手机号脱敏）。";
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
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("distributor", distributorReadFacade.getDistributorDetail(tenantId, distributorId));
        data.put("tierChangeLogs", distributorReadFacade.listTierChangeLogs(tenantId, distributorId));
        data.put("reparentLogs", distributorReadFacade.listReparentLogs(tenantId, distributorId));
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }
}
