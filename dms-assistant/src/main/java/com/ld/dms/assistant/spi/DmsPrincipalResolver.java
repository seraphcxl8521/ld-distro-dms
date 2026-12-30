package com.ld.dms.assistant.spi;

import cn.dev33.satoken.stp.StpLogic;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 将 DMS 三通道 Sa-Token 登录态桥接为 kit 通用 {@link PrincipalContext}。
 * 仅接受 TENANT 与 PLATFORM 通道；tenantId 只从 Token-Session 读取，绝不信任请求头 X-Tenant-Id；
 * DISTRIBUTOR、停用账号与未登录返回空（kit 映射 401），停用租户抛出 TENANT_SUSPENDED（宿主映射 403/40302）。
 */
public class DmsPrincipalResolver implements PrincipalResolver {

    public static final String AUDIENCE_TENANT = "TENANT";
    public static final String AUDIENCE_PLATFORM = "PLATFORM";
    public static final String PLATFORM_TENANT_ID = "0";
    public static final String PLATFORM_ADMIN_AUTHORITY = "PLATFORM_ADMIN";

    private final TenantQueryFacade tenantQueryFacade;

    public DmsPrincipalResolver(TenantQueryFacade tenantQueryFacade) {
        this.tenantQueryFacade = Objects.requireNonNull(tenantQueryFacade, "tenantQueryFacade");
    }

    @Override
    public Optional<PrincipalContext> resolveCurrent() {
        if (IamStpKit.TENANT.isLogin()) {
            return resolveTenant();
        }
        if (IamStpKit.PLATFORM.isLogin()) {
            return resolvePlatform();
        }
        // DISTRIBUTOR 通道与匿名请求均不开放帮助助手
        return Optional.empty();
    }

    private Optional<PrincipalContext> resolveTenant() {
        Long tenantId = IamStpKit.getTenantIdFromTokenSession(IamStpKit.TENANT);
        Long userId = positiveLoginId(IamStpKit.TENANT);
        if (tenantId == null || tenantId <= 0 || userId == null) {
            return Optional.empty();
        }
        if (!tenantQueryFacade.isTenantActive(tenantId)) {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
        Optional<TenantUserSecuritySnapshot> security = tenantQueryFacade.findTenantUserSecurity(tenantId, userId);
        if (security.isEmpty() || !security.get().active()) {
            return Optional.empty();
        }
        return Optional.of(new PrincipalContext(
                String.valueOf(tenantId),
                String.valueOf(userId),
                AUDIENCE_TENANT,
                security.get().permissionCodes(),
                Map.of(),
                false,
                PrincipalContext.ActorType.HUMAN
        ));
    }

    private Optional<PrincipalContext> resolvePlatform() {
        Long adminId = positiveLoginId(IamStpKit.PLATFORM);
        if (adminId == null) {
            return Optional.empty();
        }
        return Optional.of(new PrincipalContext(
                PLATFORM_TENANT_ID,
                String.valueOf(adminId),
                AUDIENCE_PLATFORM,
                Set.of(PLATFORM_ADMIN_AUTHORITY),
                Map.of(),
                false,
                PrincipalContext.ActorType.HUMAN
        ));
    }

    private static Long positiveLoginId(StpLogic logic) {
        Object loginId = logic.getLoginIdDefaultNull();
        if (loginId == null) {
            return null;
        }
        long value;
        if (loginId instanceof Number number) {
            value = number.longValue();
        } else {
            try {
                value = Long.parseLong(loginId.toString());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return value > 0 ? value : null;
    }
}
