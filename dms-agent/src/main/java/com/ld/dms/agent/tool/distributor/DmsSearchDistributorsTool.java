package com.ld.dms.agent.tool.distributor;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.distributor.api.DistributorReadFacade;
import com.ld.dms.distributor.api.DistributorReadFacade.DistributorSearchQuery;
import com.ld.dms.distributor.api.DistributorReadFacade.DistributorSummary;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 分销商只读检索工具：按状态、等级或关键词分页查询脱敏摘要，手机号仅返回脱敏值。
 */
@Component
public class DmsSearchDistributorsTool implements AiTool {

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "status": {
                  "type": "string",
                  "enum": ["PENDING", "ACTIVE", "REJECTED", "FROZEN", "TERMINATED"],
                  "description": "分销商状态"
                },
                "tierId": {"type": "integer", "minimum": 1, "description": "分销商等级ID"},
                "keyword": {"type": "string", "description": "按昵称或分销商编号模糊搜索"},
                "page": {"type": "integer", "minimum": 1, "default": 1},
                "size": {"type": "integer", "minimum": 1, "maximum": 50, "default": 20}
              }
            }
            """;

    private final DistributorReadFacade distributorReadFacade;
    private final PiiSanitizer piiSanitizer;

    public DmsSearchDistributorsTool(DistributorReadFacade distributorReadFacade,
                                     PiiSanitizer piiSanitizer) {
        this.distributorReadFacade = distributorReadFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_search_distributors";
    }

    @Override
    public String title() {
        return "检索分销商";
    }

    @Override
    public String description() {
        return "按状态、等级或关键词分页检索当前租户分销商脱敏摘要（手机号脱敏，默认 20 条，最多 50 条）。";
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
        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        PaginationGuard.Page page = PaginationGuard.resolve(args);
        DistributorSearchQuery query = new DistributorSearchQuery(
                parseStatus(args.get("status")),
                DistributorToolSupport.optionalPositiveLong(args, "tierId"),
                DistributorToolSupport.optionalText(args.get("keyword")),
                page.page(),
                page.size());
        PageResult<DistributorSummary> result = distributorReadFacade.searchDistributors(tenantId, query);
        return ToolExecutionResult.ok(piiSanitizer.sanitize(result));
    }

    private DistributorStatus parseStatus(Object raw) {
        String text = DistributorToolSupport.optionalText(raw);
        if (text == null) {
            return null;
        }
        try {
            return DistributorStatus.valueOf(text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw AiException.badRequest("Invalid distributor status: " + text);
        }
    }
}
