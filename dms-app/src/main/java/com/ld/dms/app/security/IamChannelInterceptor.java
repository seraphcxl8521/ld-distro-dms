package com.ld.dms.app.security;

import cn.dev33.satoken.stp.StpLogic;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.server.RequestPath;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;

import java.util.List;

/**
 * 三通道鉴权与租户上下文拦截器：按路径前缀严格隔离 platform / tenant / distributor 三套会话，
 * tenant 与 distributor 的 tenantId 只从 Token-Session 读取，绝不信任请求头 X-Tenant-Id。
 */
public class IamChannelInterceptor implements HandlerInterceptor {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final List<String> LOGIN_WHITELIST = List.of(
            "/api/platform/v1/auth/login",
            "/api/tenant/v1/auth/login",
            "/api/distributor/v1/auth/login",
            "/api/distributor/v1/auth/register");

    private static final String PLATFORM_BASE = "/api/platform";
    private static final String TENANT_BASE = "/api/tenant";
    private static final String DISTRIBUTOR_BASE = "/api/distributor";

    private final TenantQueryFacade tenantQueryFacade;
    private final ObjectProvider<DistributorStatusFacade> distributorStatusFacadeProvider;

    public IamChannelInterceptor(TenantQueryFacade tenantQueryFacade) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.distributorStatusFacadeProvider = null;
    }

    public IamChannelInterceptor(TenantQueryFacade tenantQueryFacade,
            ObjectProvider<DistributorStatusFacade> distributorStatusFacadeProvider) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.distributorStatusFacadeProvider = distributorStatusFacadeProvider;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = pathWithinApplication(request);
        if (isLoginWhitelisted(path)) {
            return true;
        }
        if (isUnder(path, PLATFORM_BASE)) {
            authenticatePlatform();
        } else if (isUnder(path, TENANT_BASE)) {
            bindTenantChannel(IamStpKit.TENANT, "跨通道无权访问租户接口", IamStpKit.PLATFORM, IamStpKit.DISTRIBUTOR);
        } else if (isUnder(path, DISTRIBUTOR_BASE)) {
            bindTenantChannel(IamStpKit.DISTRIBUTOR, "跨通道无权访问分销商接口", IamStpKit.PLATFORM, IamStpKit.TENANT);
            checkDistributorActive();
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        // 无条件清理，防止 Tomcat 线程复用导致租户上下文串染
        TenantContext.clear();
    }

    private static void authenticatePlatform() {
        if (IamStpKit.PLATFORM.isLogin()) {
            TenantContext.setTenantId(TenantContext.PLATFORM_TENANT_ID);
            return;
        }
        if (IamStpKit.TENANT.isLogin() || IamStpKit.DISTRIBUTOR.isLogin()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "跨通道无权访问平台接口");
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }

    private void bindTenantChannel(StpLogic channel, String crossChannelMessage, StpLogic... otherChannels) {
        if (!channel.isLogin()) {
            for (StpLogic other : otherChannels) {
                if (other.isLogin()) {
                    throw new BusinessException(ErrorCode.FORBIDDEN, crossChannelMessage);
                }
            }
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        Long tenantId = IamStpKit.getTenantIdFromTokenSession(channel);
        if (tenantId == null || tenantId <= 0) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (!tenantQueryFacade.isTenantActive(tenantId)) {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
        TenantContext.setTenantId(tenantId);
    }

    private void checkDistributorActive() {
        DistributorStatusFacade facade = distributorStatusFacadeProvider == null
                ? null
                : distributorStatusFacadeProvider.getIfAvailable();
        if (facade == null) {
            return;
        }
        long tenantId = TenantContext.requireTenantId();
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        if (!facade.isActive(tenantId, distributorId)) {
            TenantContext.clear();
            throw new BusinessException(ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        }
    }

    private static boolean isLoginWhitelisted(String path) {
        for (String pattern : LOGIN_WHITELIST) {
            if (PATH_MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isUnder(String path, String base) {
        return path.equals(base) || path.startsWith(base + "/");
    }

    /**
     * 使用与 HandlerMapping 相同的路径解析结果（已去除路径参数并规范化），避免原始 URI 与路由匹配口径不一致。
     */
    private static String pathWithinApplication(HttpServletRequest request) {
        RequestPath requestPath = ServletRequestPathUtils.hasParsedRequestPath(request)
                ? ServletRequestPathUtils.getParsedRequestPath(request)
                : ServletRequestPathUtils.parse(request);
        return requestPath.pathWithinApplication().value();
    }
}
