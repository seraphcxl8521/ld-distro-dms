package com.ld.dms.agent.scope;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.oauth.scope.ResourceScopeCatalogProvider.ResourceScopeOption;
import com.ld.dms.tenant.api.TenantPermission;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DmsAgentDomainsAndScopeProviderTest {

    private final DmsResourceScopeCatalogProvider provider = new DmsResourceScopeCatalogProvider();

    @Test
    void allFiveDomainsAreDeclaredInOrder() {
        assertThat(DmsAgentDomains.allDomains()).containsExactly(
                "distributor", "order", "commission", "settlement", "system");
        assertThat(DmsAgentDomains.labels()).containsEntry("distributor", "分销商")
                .containsEntry("order", "订单与售后")
                .containsEntry("commission", "分润")
                .containsEntry("settlement", "结算与提现")
                .containsEntry("system", "系统与集成");
    }

    @Test
    void availableDomainsAreTrimmedByActualTenantPermissions() {
        List<String> all = List.of(
                TenantPermission.DISTRIBUTOR_READ.code(),
                TenantPermission.ORDER_READ.code(),
                TenantPermission.COMMISSION_RULE_READ.code(),
                TenantPermission.SETTLEMENT_READ.code(),
                TenantPermission.TENANT_SETTING_READ.code());
        assertThat(DmsAgentDomains.availableDomains(all)).containsExactly(
                "distributor", "order", "commission", "settlement", "system");

        assertThat(DmsAgentDomains.availableDomains(List.of(TenantPermission.ORDER_READ.code())))
                .containsExactly("order");
        assertThat(DmsAgentDomains.availableDomains(List.of(TenantPermission.COMMISSION_RECORD_READ.code())))
                .containsExactly("commission");
        assertThat(DmsAgentDomains.availableDomains(List.of(
                TenantPermission.AUDIT_READ.code(), TenantPermission.EXPORT_EXECUTE.code())))
                .isEmpty();
        assertThat(DmsAgentDomains.availableDomains(Set.of())).isEmpty();
    }

    @Test
    void domainAllowCheckMatchesPermissionMapping() {
        assertThat(DmsAgentDomains.isAllowed("settlement", List.of(TenantPermission.SETTLEMENT_READ.code())))
                .isTrue();
        assertThat(DmsAgentDomains.isAllowed("settlement", List.of(TenantPermission.ORDER_READ.code())))
                .isFalse();
        assertThat(DmsAgentDomains.isAllowed("unknown", List.of(TenantPermission.ORDER_READ.code())))
                .isFalse();
        assertThat(DmsAgentDomains.requiredPermissions("system"))
                .containsExactly(TenantPermission.TENANT_SETTING_READ.code());
    }

    @Test
    void providerReturnsOnlyPermittedDomainOptionsForTenantPrincipal() {
        PrincipalContext principal = new PrincipalContext("1", "11", "TENANT",
                Set.of(TenantPermission.ORDER_READ.code(), TenantPermission.SETTLEMENT_READ.code()),
                Map.of(), false, PrincipalContext.ActorType.HUMAN);

        Map<String, List<ResourceScopeOption>> options = provider.availableScopes(principal);

        assertThat(options).containsOnlyKeys("domains");
        assertThat(options.get("domains")).extracting(ResourceScopeOption::dimension, ResourceScopeOption::value,
                        ResourceScopeOption::label)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("domains", "order", "订单与售后"),
                        org.assertj.core.groups.Tuple.tuple("domains", "settlement", "结算与提现"));
        assertThat(provider.defaultSelection(principal))
                .containsEntry("domains", List.of("order", "settlement"));
    }

    @Test
    void providerRejectsPlatformAndDistributorChannels() {
        PrincipalContext platform = new PrincipalContext("0", "1", "PLATFORM",
                Set.of("PLATFORM_ADMIN"), Map.of(), true, PrincipalContext.ActorType.HUMAN);
        assertThatThrownBy(() -> provider.availableScopes(platform))
                .isInstanceOf(AiException.class)
                .hasMessageContaining("tenant operator")
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        PrincipalContext distributor = new PrincipalContext("1", "21", "DISTRIBUTOR",
                Set.of(), Map.of(), false, PrincipalContext.ActorType.HUMAN);
        assertThatThrownBy(() -> provider.availableScopes(distributor))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(403);

        assertThatThrownBy(() -> provider.availableScopes(null))
                .isInstanceOf(AiException.class)
                .extracting(ex -> ((AiException) ex).getCode()).isEqualTo(401);
    }
}
