package com.ld.dms.agent.scope;

import com.ld.dms.tenant.api.TenantPermission;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 外部 Agent 一期只读业务域目录：5 个域及其对应的租户 RBAC 权限点映射。
 */
public final class DmsAgentDomains {

    public static final String DIMENSION = "domains";
    public static final String AUDIENCE_TENANT = "TENANT";

    public static final String DISTRIBUTOR = "distributor";
    public static final String ORDER = "order";
    public static final String COMMISSION = "commission";
    public static final String SETTLEMENT = "settlement";
    public static final String SYSTEM = "system";

    public static final String PERMISSION_ADMIN_WRITE = TenantPermission.IAM_USER_WRITE.code();
    public static final String PERMISSION_ADMIN_READ = TenantPermission.IAM_USER_READ.code();

    private record Domain(String value, String label, Set<String> permissions) {
    }

    private static final List<Domain> DOMAINS = List.of(
            new Domain(DISTRIBUTOR, "分销商", Set.of(TenantPermission.DISTRIBUTOR_READ.code())),
            new Domain(ORDER, "订单与售后", Set.of(TenantPermission.ORDER_READ.code())),
            new Domain(COMMISSION, "分润", Set.of(
                    TenantPermission.COMMISSION_RULE_READ.code(),
                    TenantPermission.COMMISSION_RECORD_READ.code())),
            new Domain(SETTLEMENT, "结算与提现", Set.of(TenantPermission.SETTLEMENT_READ.code())),
            new Domain(SYSTEM, "系统与集成", Set.of(TenantPermission.TENANT_SETTING_READ.code()))
    );

    private static final Map<String, Domain> BY_VALUE = DOMAINS.stream()
            .collect(Collectors.toUnmodifiableMap(Domain::value, domain -> domain));

    private DmsAgentDomains() {
    }

    public static List<String> allDomains() {
        return DOMAINS.stream().map(Domain::value).toList();
    }

    public static List<String> availableDomains(Collection<String> permissionCodes) {
        if (permissionCodes == null || permissionCodes.isEmpty()) {
            return List.of();
        }
        return DOMAINS.stream()
                .filter(domain -> hasAnyPermission(domain, permissionCodes))
                .map(Domain::value)
                .toList();
    }

    public static boolean isAllowed(String domain, Collection<String> permissionCodes) {
        Domain target = domain == null ? null : BY_VALUE.get(domain);
        return target != null && hasAnyPermission(target, permissionCodes);
    }

    public static String label(String domain) {
        Domain target = domain == null ? null : BY_VALUE.get(domain);
        return target == null ? domain : target.label();
    }

    public static Map<String, String> labels() {
        Map<String, String> labels = new LinkedHashMap<>();
        DOMAINS.forEach(domain -> labels.put(domain.value(), domain.label()));
        return Collections.unmodifiableMap(labels);
    }

    public static Set<String> requiredPermissions(String domain) {
        Domain target = domain == null ? null : BY_VALUE.get(domain);
        return target == null ? Set.of() : target.permissions();
    }

    private static boolean hasAnyPermission(Domain domain, Collection<String> permissionCodes) {
        for (String permission : domain.permissions()) {
            if (permissionCodes.contains(permission)) {
                return true;
            }
        }
        return false;
    }
}
