package com.ld.dms.agent.tool.system;

import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.integration.api.IntegrationQueryFacade;
import com.ld.dms.integration.application.callback.CallbackLogItemView;
import com.ld.dms.integration.application.callback.CallbackLogQuery;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class DmsSearchSystemDiagnosticsTool implements AiTool {

    static final String MODE_TENANT_SETTINGS = "tenant_settings";
    static final String MODE_FAILED_CALLBACKS = "failed_callbacks";
    static final String MODE_HELP_DOCS = "help_docs";

    private static final int DEFAULT_HELP_LIMIT = 5;
    private static final int MAX_HELP_LIMIT = 10;
    private static final int MAX_CONTENT_CHARS = 900;

    private final TenantQueryFacade tenantQueryFacade;
    private final IntegrationQueryFacade integrationQueryFacade;
    private final KnowledgeSearchService knowledgeSearchService;
    private final PiiSanitizer piiSanitizer;

    public DmsSearchSystemDiagnosticsTool(TenantQueryFacade tenantQueryFacade,
                                          IntegrationQueryFacade integrationQueryFacade,
                                          KnowledgeSearchService knowledgeSearchService,
                                          PiiSanitizer piiSanitizer) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.integrationQueryFacade = integrationQueryFacade;
        this.knowledgeSearchService = knowledgeSearchService;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "dms_search_system_diagnostics";
    }

    @Override
    public String title() {
        return "系统诊断与帮助检索";
    }

    @Override
    public String description() {
        return "只读系统诊断，按 mode 区分：tenant_settings 查询当前租户业务规则总配置（需 tenant:setting:read）；failed_callbacks 分页查询开放回调失败日志摘要（需 tenant:setting:read，不含回调原文与密钥/签名）；help_docs 检索帮助知识包（按 TENANT 受众过滤，返回命中文段与可用站内路由）。";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {"type":"object","properties":{
                  "mode":{"type":"string","enum":["tenant_settings","failed_callbacks","help_docs"]},
                  "query":{"type":"string","description":"help_docs 模式的帮助问题或关键词"},
                  "module":{"type":"string","description":"help_docs 模式的可选模块过滤"},
                  "limit":{"type":"integer","minimum":1,"maximum":10,"default":5},
                  "channelCode":{"type":"string","description":"failed_callbacks 模式的渠道编码"},
                  "eventType":{"type":"string","description":"failed_callbacks 模式的事件类型"},
                  "eventId":{"type":"string","description":"failed_callbacks 模式的事件 ID"},
                  "from":{"type":"string","description":"failed_callbacks 模式的创建时间下界（含），ISO-8601"},
                  "to":{"type":"string","description":"failed_callbacks 模式的创建时间上界（不含），ISO-8601"},
                  "page":{"type":"integer","minimum":1},
                  "size":{"type":"integer","minimum":1,"maximum":50}
                },"required":["mode"]}
                """;
    }

    @Override
    public List<String> requiredAuthorities() {
        return List.of();
    }

    @Override
    public boolean isVisibleTo(PrincipalContext principal) {
        return AiTool.super.isVisibleTo(principal)
                && SystemToolSupport.domainGranted(principal, DmsAgentDomains.SYSTEM);
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        PrincipalContext principal = SystemToolSupport.requirePrincipal(context);
        long tenantId = SystemToolSupport.tenantId(principal);
        String mode = SystemToolSupport.requireString(arguments, "mode");
        Map<String, Object> data = switch (mode) {
            case MODE_TENANT_SETTINGS -> tenantSettings(principal, tenantId);
            case MODE_FAILED_CALLBACKS -> failedCallbacks(principal, tenantId, arguments);
            case MODE_HELP_DOCS -> helpDocs(principal, arguments);
            default -> throw AiException.badRequest(
                    "mode 仅支持 tenant_settings、failed_callbacks、help_docs");
        };
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }

    private Map<String, Object> tenantSettings(PrincipalContext principal, long tenantId) {
        requireSettingRead(principal);
        TenantSettingSnapshot setting = SystemToolSupport.callFacade(
                () -> tenantQueryFacade.getTenantSetting(tenantId));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", MODE_TENANT_SETTINGS);
        data.put("tenantId", setting.tenantId());
        data.put("autoApproveDistributor", setting.autoApproveDistributor());
        data.put("selfPurchaseCommission", setting.selfPurchaseCommission());
        data.put("settlementWindowDays", setting.settlementWindowDays());
        data.put("maxCommissionDepth", setting.maxCommissionDepth());
        data.put("withdrawMinAmount", setting.withdrawMinAmount());
        data.put("withdrawFeeRateBps", setting.withdrawFeeRateBps());
        data.put("withdrawAutoApproveLimit", setting.withdrawAutoApproveLimit());
        return data;
    }

    private Map<String, Object> failedCallbacks(PrincipalContext principal, long tenantId,
                                                Map<String, Object> arguments) {
        requireSettingRead(principal);
        PaginationGuard.Page page = PaginationGuard.resolve(arguments);
        CallbackLogQuery query = new CallbackLogQuery(
                SystemToolSupport.optionalString(arguments, "channelCode"),
                SystemToolSupport.optionalEnum(arguments, "eventType", CallbackEventType.class),
                null,
                SystemToolSupport.optionalString(arguments, "eventId"),
                SystemToolSupport.optionalDateTime(arguments, "from"),
                SystemToolSupport.optionalDateTime(arguments, "to"),
                null,
                null,
                page.page(),
                page.size());
        PageResult<CallbackLogItemView> result = SystemToolSupport.callFacade(
                () -> integrationQueryFacade.pageFailedCallbacks(tenantId, query));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", MODE_FAILED_CALLBACKS);
        data.put("items", result.items());
        data.put("total", result.total());
        data.put("pageNo", result.pageNo());
        data.put("pageSize", result.pageSize());
        return data;
    }

    private Map<String, Object> helpDocs(PrincipalContext principal, Map<String, Object> arguments) {
        String query = SystemToolSupport.requireString(arguments, "query");
        String module = SystemToolSupport.optionalString(arguments, "module");
        int limit = SystemToolSupport.intArg(arguments, "limit", DEFAULT_HELP_LIMIT, 1, MAX_HELP_LIMIT);
        // 外部 Agent 仅面向租户运营账号：固定以 TENANT 受众、非超管视角过滤知识包
        PrincipalContext tenantPrincipal = new PrincipalContext(
                principal.tenantId(),
                principal.userId(),
                DmsAgentDomains.AUDIENCE_TENANT,
                principal.authorities(),
                principal.resourceScopes(),
                false,
                principal.actorType());
        KnowledgeModels.SearchResult searchResult =
                knowledgeSearchService.search(tenantPrincipal, query, module, limit, List.of());
        List<Map<String, Object>> hits = new ArrayList<>();
        if (searchResult != null && searchResult.hits() != null) {
            for (KnowledgeModels.SearchHit hit : searchResult.hits()) {
                KnowledgeModels.Chunk chunk = hit.chunk();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", chunk.id());
                row.put("referenceId", chunk.referenceId());
                row.put("docId", chunk.docId());
                row.put("docTitle", chunk.docTitle());
                row.put("sectionId", chunk.sectionId());
                row.put("sectionTitle", chunk.sectionTitle());
                row.put("module", chunk.module());
                row.put("content", truncate(chunk.content(), MAX_CONTENT_CHARS));
                row.put("score", hit.score());
                hits.add(row);
            }
        }
        List<Map<String, Object>> routes = new ArrayList<>();
        for (KnowledgeModels.Route route
                : knowledgeSearchService.lookupPermittedRoutes(tenantPrincipal, query, limit)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("path", route.path());
            row.put("title", route.title());
            row.put("module", route.module());
            routes.add(row);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", MODE_HELP_DOCS);
        data.put("query", query);
        data.put("module", module);
        data.put("searchMode", searchResult == null ? "EMPTY" : searchResult.mode());
        data.put("hits", hits);
        data.put("routes", routes);
        return data;
    }

    private void requireSettingRead(PrincipalContext principal) {
        String authority = TenantPermission.TENANT_SETTING_READ.code();
        if (!principal.hasAuthority(authority)) {
            throw AiException.forbidden("Missing required authority: " + authority);
        }
    }

    private String truncate(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars);
    }
}
