package com.ld.dms.agent.scope;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.oauth.scope.ResourceScopeCatalogProvider;

import java.util.List;
import java.util.Map;

/**
 * 授权页业务域选项：按当前租户运营账号实时 RBAC 权限裁剪 5 个只读域，拒绝非 TENANT 通道。
 */
public class DmsResourceScopeCatalogProvider implements ResourceScopeCatalogProvider {

    @Override
    public Map<String, List<ResourceScopeOption>> availableScopes(PrincipalContext principal) {
        if (principal == null) {
            throw AiException.unauthorized("Unauthenticated principal");
        }
        if (!DmsAgentDomains.AUDIENCE_TENANT.equals(principal.audience())) {
            throw AiException.forbidden("Only tenant operator accounts can access agent OAuth scopes");
        }
        List<ResourceScopeOption> options = DmsAgentDomains.availableDomains(principal.authorities()).stream()
                .map(domain -> new ResourceScopeOption(DmsAgentDomains.DIMENSION, domain,
                        DmsAgentDomains.label(domain)))
                .toList();
        return Map.of(DmsAgentDomains.DIMENSION, options);
    }
}
