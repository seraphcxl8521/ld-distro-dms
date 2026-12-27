package com.ld.dms.tenant.application.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.tenant.infrastructure.security.LoginAttemptService;
import com.ld.dms.tenant.infrastructure.security.PasswordService;
import org.springframework.stereotype.Service;

/**
 * 平台超管认证服务：登录防爆破、会话签发/注销、当前账号查询与修改密码。
 */
@Service
public class PlatformAuthService {

    private static final String ACTION_LOGIN = "PLATFORM_LOGIN";
    private static final String ACTION_LOGOUT = "PLATFORM_LOGOUT";
    private static final String ACTION_PASSWORD_CHANGE = "PLATFORM_PASSWORD_CHANGE";

    private final UserMapper userMapper;
    private final PasswordService passwordService;
    private final LoginAttemptService loginAttemptService;

    public PlatformAuthService(UserMapper userMapper,
                               PasswordService passwordService,
                               LoginAttemptService loginAttemptService) {
        this.userMapper = userMapper;
        this.passwordService = passwordService;
        this.loginAttemptService = loginAttemptService;
    }

    public PlatformLoginResult login(String username, String password, String clientIp) {
        if (username == null || username.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        loginAttemptService.checkNotLocked(IamStpKit.TYPE_PLATFORM, TenantContext.PLATFORM_TENANT_ID, username);
        UserEntity user = TenantContext.runAsPlatform(() -> userMapper.selectOne(new QueryWrapper<UserEntity>()
                .eq("tenant_id", TenantContext.PLATFORM_TENANT_ID)
                .eq("username", username)
                .eq("account_type", AccountType.PLATFORM)
                .isNull("deleted_at")));
        if (user == null || !passwordService.matches(password, user.getPasswordHash())) {
            loginAttemptService.recordFailure(IamStpKit.TYPE_PLATFORM, TenantContext.PLATFORM_TENANT_ID, username);
            PlatformAudit.log(ACTION_LOGIN, user == null ? null : user.getId(), "USER",
                    user == null ? username : String.valueOf(user.getId()), "FAIL", clientIp, "invalid credentials");
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            PlatformAudit.log(ACTION_LOGIN, user.getId(), "USER", String.valueOf(user.getId()), "FAIL", clientIp,
                    "account disabled");
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        loginAttemptService.clearFailures(IamStpKit.TYPE_PLATFORM, TenantContext.PLATFORM_TENANT_ID, username);
        IamStpKit.PLATFORM.login(user.getId());
        IamStpKit.PLATFORM.getTokenSession().set(IamStpKit.SESSION_USERNAME, user.getUsername());
        String token = IamStpKit.PLATFORM.getTokenValue();
        PlatformAudit.log(ACTION_LOGIN, user.getId(), "USER", String.valueOf(user.getId()), "SUCCESS", clientIp,
                "username=" + user.getUsername());
        return new PlatformLoginResult(token, user.getId(), user.getUsername());
    }

    public void logout(long userId, String clientIp) {
        IamStpKit.PLATFORM.logout();
        PlatformAudit.log(ACTION_LOGOUT, userId, "USER", String.valueOf(userId), "SUCCESS", clientIp, "logout");
    }

    public PlatformAdminView currentAdmin(long userId) {
        UserEntity user = TenantContext.runAsPlatform(() -> userMapper.selectOne(new QueryWrapper<UserEntity>()
                .eq("tenant_id", TenantContext.PLATFORM_TENANT_ID)
                .eq("id", userId)
                .eq("account_type", AccountType.PLATFORM)
                .isNull("deleted_at")));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "平台管理员不存在");
        }
        return new PlatformAdminView(user.getId(), user.getUsername(), user.getMobileMasked(),
                user.getStatus(), user.getCreatedAt());
    }

    public void changePassword(long userId, String oldPassword, String newPassword, String clientIp) {
        if (newPassword == null || newPassword.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码不能为空");
        }
        UserEntity user = TenantContext.runAsPlatform(() -> userMapper.selectOne(new QueryWrapper<UserEntity>()
                .eq("tenant_id", TenantContext.PLATFORM_TENANT_ID)
                .eq("id", userId)
                .eq("account_type", AccountType.PLATFORM)
                .isNull("deleted_at")));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "平台管理员不存在");
        }
        if (!passwordService.matches(oldPassword, user.getPasswordHash())) {
            PlatformAudit.log(ACTION_PASSWORD_CHANGE, userId, "USER", String.valueOf(userId), "FAIL", clientIp,
                    "old password mismatch");
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "原密码错误");
        }
        user.setPasswordHash(passwordService.encode(newPassword));
        TenantContext.runAsPlatform(() -> userMapper.updateById(user));
        IamStpKit.PLATFORM.kickout(userId);
        PlatformAudit.log(ACTION_PASSWORD_CHANGE, userId, "USER", String.valueOf(userId), "SUCCESS", clientIp,
                "password changed");
    }
}
