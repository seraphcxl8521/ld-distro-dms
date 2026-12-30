package com.ld.dms.agent.scope;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.oauth.scope.WorkspaceMetaProvider;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSummaryView;

/**
 * 将授权页工作区名称映射为当前租户真实名称（tnt_tenant.tenant_name）。
 */
public class DmsWorkspaceMetaProvider implements WorkspaceMetaProvider {

    private final TenantQueryFacade tenantQueryFacade;

    public DmsWorkspaceMetaProvider(TenantQueryFacade tenantQueryFacade) {
        this.tenantQueryFacade = tenantQueryFacade;
    }

    @Override
    public WorkspaceMeta workspace(PrincipalContext principal) {
        if (principal == null) {
            return new WorkspaceMeta("");
        }
        long tenantId = parseTenantId(principal.tenantId());
        if (tenantId <= 0) {
            return new WorkspaceMeta(principal.tenantId());
        }
        return tenantQueryFacade.findTenantSummary(tenantId)
                .map(TenantSummaryView::tenantName)
                .filter(name -> name != null && !name.isBlank())
                .map(WorkspaceMeta::new)
                .orElseGet(() -> new WorkspaceMeta(principal.tenantId()));
    }

    private long parseTenantId(String value) {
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
