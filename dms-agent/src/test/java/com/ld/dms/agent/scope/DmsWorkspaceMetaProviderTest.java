package com.ld.dms.agent.scope;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSummaryView;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DmsWorkspaceMetaProviderTest {

    private final TenantQueryFacade tenantQueryFacade = mock(TenantQueryFacade.class);
    private final DmsWorkspaceMetaProvider provider = new DmsWorkspaceMetaProvider(tenantQueryFacade);

    @Test
    void returnsRealTenantName() {
        when(tenantQueryFacade.findTenantSummary(1L))
                .thenReturn(Optional.of(new TenantSummaryView(1L, "tenant-a", "领克 4S 店", true)));

        assertThat(provider.workspace(tenantPrincipal("1")).workspaceName()).isEqualTo("领克 4S 店");
    }

    @Test
    void fallsBackToTenantIdWhenTenantMissingOrNameBlank() {
        when(tenantQueryFacade.findTenantSummary(2L)).thenReturn(Optional.empty());
        when(tenantQueryFacade.findTenantSummary(3L))
                .thenReturn(Optional.of(new TenantSummaryView(3L, "tenant-c", "  ", true)));

        assertThat(provider.workspace(tenantPrincipal("2")).workspaceName()).isEqualTo("2");
        assertThat(provider.workspace(tenantPrincipal("3")).workspaceName()).isEqualTo("3");
    }

    @Test
    void platformAndNullPrincipalDoNotQueryTenantFacade() {
        PrincipalContext platform = new PrincipalContext("0", "1", "PLATFORM",
                Set.of("PLATFORM_ADMIN"), Map.of(), true, PrincipalContext.ActorType.HUMAN);
        assertThat(provider.workspace(platform).workspaceName()).isEqualTo("0");
        assertThat(provider.workspace(null).workspaceName()).isEmpty();
        verifyNoInteractions(tenantQueryFacade);
    }

    private PrincipalContext tenantPrincipal(String tenantId) {
        return new PrincipalContext(tenantId, "11", "TENANT", Set.of("order:read"),
                Map.of(), false, PrincipalContext.ActorType.HUMAN);
    }
}
