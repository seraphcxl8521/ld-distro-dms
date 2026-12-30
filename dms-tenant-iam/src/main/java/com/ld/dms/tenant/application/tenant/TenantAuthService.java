package com.ld.dms.tenant.application.tenant;

import cn.dev33.satoken.stp.StpLogic;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantBrandingView;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.tenant.infrastructure.security.LoginAttemptService;
import com.ld.dms.common.security.PasswordService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 租户端认证服务：登录、登出、当前账号查询与修改密码。
 * 登录经 tenantCode 定位租户并校验租户状态，签发强绑定 tenantId 的 tenant 通道 Token。
 */
@Service
public class TenantAuthService {

    private static final String TARGET_USER = "USER";
    private static final String ACTION_LOGIN = "TENANT_LOGIN";
    private static final String ACTION_LOGOUT = "TENANT_LOGOUT";
    private static final String ACTION_CHANGE_PASSWORD = "TENANT_CHANGE_PASSWORD";

    private final TenantQueryFacade tenantQueryFacade;
    private final LoginAttemptService loginAttemptService;
    private final PasswordService passwordService;
    private final UserMapper userMapper;

    public TenantAuthService(TenantQueryFacade tenantQueryFacade,
                             LoginAttemptService loginAttemptService,
                             PasswordService passwordService,
                             UserMapper userMapper) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.loginAttemptService = loginAttemptService;
        this.passwordService = passwordService;
        this.userMapper = userMapper;
    }

    public TenantLoginResult login(String tenantCode, String username, String password, String clientIp) {
        if (username == null || username.isBlank() || password == null) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        TenantSummary tenant = tenantQueryFacade.findByCode(tenantCode)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        long tenantId = tenant.id();
        if (tenant.status() == TenantStatus.SUSPENDED) {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
        loginAttemptService.checkNotLocked(IamStpKit.TYPE_TENANT, tenantId, username);

        UserEntity user = TenantContext.runInTenant(tenantId, () -> userMapper.selectOne(
                new QueryWrapper<UserEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("username", username)
                        .eq("account_type", AccountType.TENANT)
                        .isNull("deleted_at")));
        if (user == null || !passwordService.matches(password, user.getPasswordHash())) {
            loginAttemptService.recordFailure(IamStpKit.TYPE_TENANT, tenantId, username);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        loginAttemptService.clearFailures(IamStpKit.TYPE_TENANT, tenantId, username);

        StpLogic tenantLogic = IamStpKit.TENANT;
        tenantLogic.login(user.getId());
        tenantLogic.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
        tenantLogic.getTokenSession().set(IamStpKit.SESSION_USERNAME, user.getUsername());
        // 权限加载依赖当前线程已绑定的 TenantContext（StpInterfaceImpl 按租户查询角色与权限）
        List<String> roles = TenantContext.runInTenant(tenantId, () -> tenantLogic.getRoleList(user.getId()));
        List<String> permissions = TenantContext.runInTenant(tenantId, () -> tenantLogic.getPermissionList(user.getId()));

        TenantAudit.log(tenantId, user.getId(), ACTION_LOGIN, TARGET_USER, String.valueOf(user.getId()),
                TenantAudit.RESULT_SUCCESS, clientIp, "tenantCode=" + tenant.tenantCode());
        return new TenantLoginResult(tenantLogic.getTokenValue(), tenantId, tenant.tenantCode(),
                user.getId(), user.getUsername(), roles, permissions);
    }

    public void logout(long userId, String clientIp) {
        IamStpKit.TENANT.logout();
        TenantAudit.log(TenantContext.getTenantId(), userId, ACTION_LOGOUT, TARGET_USER, String.valueOf(userId),
                TenantAudit.RESULT_SUCCESS, clientIp, null);
    }

    public TenantCurrentUserView currentUser(long userId) {
        long tenantId = TenantContext.requireTenantId();
        UserEntity user = TenantContext.runInTenant(tenantId, () -> userMapper.selectOne(
                new QueryWrapper<UserEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", userId)
                        .eq("account_type", AccountType.TENANT)
                        .isNull("deleted_at")));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        StpLogic tenantLogic = IamStpKit.TENANT;
        List<String> roles = TenantContext.runInTenant(tenantId, () -> tenantLogic.getRoleList(userId));
        List<String> permissions = TenantContext.runInTenant(tenantId, () -> tenantLogic.getPermissionList(userId));
        TenantBrandingView branding = tenantQueryFacade.getTenantBranding(tenantId);
        return new TenantCurrentUserView(tenantId, user.getId(), user.getUsername(), user.getMobileMasked(),
                user.getStatus(), roles, permissions,
                branding == null ? null : branding.tenantName(),
                branding == null ? null : branding.logoUrl(),
                branding == null ? null : branding.themeColor());
    }

    public void changePassword(long userId, String oldPassword, String newPassword, String clientIp) {
        long tenantId = TenantContext.requireTenantId();
        UserEntity user = TenantContext.runInTenant(tenantId, () -> userMapper.selectOne(
                new QueryWrapper<UserEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", userId)
                        .eq("account_type", AccountType.TENANT)
                        .isNull("deleted_at")));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        if (!passwordService.matches(oldPassword, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "原密码不正确");
        }
        UserEntity update = new UserEntity();
        update.setId(userId);
        update.setPasswordHash(passwordService.encode(newPassword));
        TenantContext.runInTenant(tenantId, () -> {
            userMapper.updateById(update);
            userMapper.incrementTokenVersion(tenantId, userId);
        });
        IamStpKit.TENANT.kickout(userId);
        TenantAudit.log(tenantId, userId, ACTION_CHANGE_PASSWORD, TARGET_USER, String.valueOf(userId),
                TenantAudit.RESULT_SUCCESS, clientIp, null);
    }
}
