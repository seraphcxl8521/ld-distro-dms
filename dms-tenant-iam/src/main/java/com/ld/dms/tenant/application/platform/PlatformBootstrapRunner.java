package com.ld.dms.tenant.application.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.security.PasswordService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 首个平台超管幂等引导器：仅当配置了引导账号密码且不存在任何未删 PLATFORM 账号时创建一次。
 * 严禁在日志或异常中输出明文密码。
 */
@Component
public class PlatformBootstrapRunner implements ApplicationRunner {

    private final UserMapper userMapper;
    private final PasswordService passwordService;
    private final String username;
    private final String password;

    public PlatformBootstrapRunner(
            UserMapper userMapper,
            PasswordService passwordService,
            @Value("${dms.security.bootstrap-admin-username:${DMS_BOOTSTRAP_ADMIN_USERNAME:}}") String username,
            @Value("${dms.security.bootstrap-admin-password:${DMS_BOOTSTRAP_ADMIN_PASSWORD:}}") String password) {
        this.userMapper = userMapper;
        this.passwordService = passwordService;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return;
        }
        String adminUsername = username.trim();
        TenantContext.runAsPlatform(() -> {
            Long existing = userMapper.selectCount(new QueryWrapper<UserEntity>()
                    .eq("account_type", AccountType.PLATFORM)
                    .isNull("deleted_at"));
            if (existing != null && existing > 0) {
                return;
            }
            UserEntity admin = new UserEntity();
            admin.setTenantId(TenantContext.PLATFORM_TENANT_ID);
            admin.setAccountType(AccountType.PLATFORM);
            admin.setUsername(adminUsername);
            admin.setPasswordHash(passwordService.encode(password));
            admin.setStatus(UserStatus.ACTIVE);
            admin.setDeleteToken(0L);
            userMapper.insert(admin);
            PlatformAudit.log("PLATFORM_BOOTSTRAP_ADMIN_CREATE", null, "USER", String.valueOf(admin.getId()),
                    "SUCCESS", "", "username=" + adminUsername);
        });
    }
}
