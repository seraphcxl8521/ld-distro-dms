package com.ld.dms.tenant.infrastructure.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpLogic;

import java.util.Objects;

/**
 * 三通道 Sa-Token StpLogic 注册中心：platform / tenant / distributor 完全隔离，
 * 每套逻辑持有独立 SaTokenConfig，不依赖全局配置与 Spring 装配顺序。
 */
public final class IamStpKit {

    public static final String TYPE_PLATFORM = "platform";
    public static final String TYPE_TENANT = "tenant";
    public static final String TYPE_DISTRIBUTOR = "distributor";

    public static final String SESSION_TENANT_ID = "tenantId";
    public static final String SESSION_USERNAME = "username";

    public static final long PC_TIMEOUT = 86400L;
    public static final long PC_ACTIVE_TIMEOUT = 7200L;
    public static final long DISTRIBUTOR_TIMEOUT = 604800L;
    public static final long DISTRIBUTOR_ACTIVE_TIMEOUT = 259200L;

    private static final String TOKEN_NAME = "Authorization";
    private static final String TOKEN_PREFIX = "Bearer";

    public static final StpLogic PLATFORM = createLogic(TYPE_PLATFORM, PC_TIMEOUT, PC_ACTIVE_TIMEOUT);
    public static final StpLogic TENANT = createLogic(TYPE_TENANT, PC_TIMEOUT, PC_ACTIVE_TIMEOUT);
    public static final StpLogic DISTRIBUTOR = createLogic(TYPE_DISTRIBUTOR, DISTRIBUTOR_TIMEOUT, DISTRIBUTOR_ACTIVE_TIMEOUT);

    private IamStpKit() {
    }

    private static StpLogic createLogic(String loginType, long timeout, long activeTimeout) {
        SaTokenConfig config = new SaTokenConfig()
                .setTimeout(timeout)
                .setActiveTimeout(activeTimeout)
                .setIsConcurrent(true)
                .setIsShare(false)
                .setTokenName(TOKEN_NAME)
                .setTokenPrefix(TOKEN_PREFIX)
                .setIsReadCookie(false)
                .setIsReadBody(false)
                .setIsPrint(false);
        return new StpLogic(loginType).setConfig(config);
    }

    /**
     * 幂等注册三套 StpLogic 到 SaManager；仅操作静态注册表，不触碰 SaTokenDao。
     */
    public static void registerToSaManager() {
        SaManager.putStpLogic(PLATFORM);
        SaManager.putStpLogic(TENANT);
        SaManager.putStpLogic(DISTRIBUTOR);
    }

    /**
     * 从当前 Token 对应的 Token-Session 读取强绑定的 tenantId；无 Token、会话缺失或值非法时返回 null。
     */
    public static Long getTenantIdFromTokenSession(StpLogic stpLogic) {
        Objects.requireNonNull(stpLogic, "stpLogic");
        String tokenValue = stpLogic.getTokenValue();
        if (tokenValue == null || tokenValue.isEmpty()) {
            return null;
        }
        SaSession tokenSession = stpLogic.getTokenSessionByToken(tokenValue, false);
        if (tokenSession == null) {
            return null;
        }
        Object tenantId = tokenSession.get(SESSION_TENANT_ID);
        if (tenantId == null) {
            return null;
        }
        if (tenantId instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.valueOf(tenantId.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
