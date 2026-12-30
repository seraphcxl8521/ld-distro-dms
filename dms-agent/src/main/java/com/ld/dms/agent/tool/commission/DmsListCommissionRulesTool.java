package com.ld.dms.agent.tool.commission;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.commission.api.CommissionQueryFacade;
import com.ld.dms.commission.application.rule.CommissionRuleOverrideView;
import com.ld.dms.commission.application.rule.CommissionRuleView;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.tenant.api.TenantPermission;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分润规则只读查询：分页返回租户规则及每条规则的 SKU/类目覆盖规则。
 */
@Component
public class DmsListCommissionRulesTool implements AiTool {

    private static final String AUTHORITY = TenantPermission.COMMISSION_RULE_READ.code();

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "page": {"type": "integer", "minimum": 1, "description": "页码，默认 1"},
                "size": {"type": "integer", "minimum": 1, "maximum": 50,
                         "description": "每页条数，默认 20，最大 50"}
              }
            }
            """;

    private final CommissionQueryFacade commissionQueryFacade;
    private final PiiSanitizer sanitizer;

    public DmsListCommissionRulesTool(CommissionQueryFacade commissionQueryFacade, PiiSanitizer sanitizer) {
        this.commissionQueryFacade = commissionQueryFacade;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "dms_list_commission_rules";
    }

    @Override
    public String title() {
        return "分润规则与覆盖规则查询";
    }

    @Override
    public String description() {
        return "分页查询租户全部分润规则（状态、策略、比例或按件固定金额配置，金额单位为分），"
                + "并为每条规则附带 SKU/类目覆盖规则；默认 20 条，最多 50 条。";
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
        PaginationGuard.Page page = PaginationGuard.resolve(arguments);
        PageResult<CommissionRuleView> result = commissionQueryFacade.listRules(
                tenantId, null, page.page(), page.size());
        List<Map<String, Object>> items = new ArrayList<>();
        if (result != null) {
            for (CommissionRuleView rule : result.items()) {
                items.add(toRule(tenantId, rule));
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

    private Map<String, Object> toRule(long tenantId, CommissionRuleView rule) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ruleId", rule.id());
        row.put("ruleName", rule.ruleName());
        row.put("version", rule.version());
        row.put("strategyType", CommissionToolSupport.name(rule.strategyType()));
        row.put("isDefault", rule.isDefault());
        row.put("status", CommissionToolSupport.name(rule.status()));
        var config = rule.ruleConfig();
        row.put("ruleConfig", config == null ? null : ruleConfigMap(
                config.strategyType(), config.calculationMode(), config.levelRates(),
                config.tierDiffRates(), config.levelFixedPerUnit(), config.tierDiffFixedPerUnit()));
        row.put("createdAt", CommissionToolSupport.formatDateTime(rule.createdAt()));
        row.put("updatedAt", CommissionToolSupport.formatDateTime(rule.updatedAt()));
        row.put("overrides", toOverrides(tenantId, rule.id()));
        return row;
    }

    private List<Map<String, Object>> toOverrides(long tenantId, long ruleId) {
        List<CommissionRuleOverrideView> overrides = commissionQueryFacade.listRuleOverrides(tenantId, ruleId);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (overrides == null) {
            return rows;
        }
        for (CommissionRuleOverrideView override : overrides) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("overrideId", override.id());
            row.put("ruleId", override.ruleId());
            row.put("scopeType", CommissionToolSupport.name(override.scopeType()));
            row.put("externalTargetId", override.externalTargetId());
            row.put("participate", override.participate());
            var overrideConfig = override.overrideConfig();
            row.put("overrideConfig", overrideConfig == null ? null : ruleConfigMap(
                    overrideConfig.strategyType(), overrideConfig.calculationMode(), overrideConfig.levelRates(),
                    overrideConfig.tierDiffRates(), overrideConfig.levelFixedPerUnit(),
                    overrideConfig.tierDiffFixedPerUnit()));
            row.put("createdAt", CommissionToolSupport.formatDateTime(override.createdAt()));
            row.put("updatedAt", CommissionToolSupport.formatDateTime(override.updatedAt()));
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> ruleConfigMap(Enum<?> strategyType, Enum<?> calculationMode,
                                              Map<Integer, Integer> levelRates, Map<Integer, Integer> tierDiffRates,
                                              Map<Integer, Long> levelFixedPerUnit,
                                              Map<Integer, Long> tierDiffFixedPerUnit) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("strategyType", CommissionToolSupport.name(strategyType));
        map.put("calculationMode", CommissionToolSupport.name(calculationMode));
        map.put("levelRates", stringKeys(levelRates));
        map.put("tierDiffRates", stringKeys(tierDiffRates));
        map.put("levelFixedPerUnitCents", stringKeys(levelFixedPerUnit));
        map.put("tierDiffFixedPerUnitCents", stringKeys(tierDiffFixedPerUnit));
        return map;
    }

    private static Map<String, Object> stringKeys(Map<Integer, ?> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }
}
