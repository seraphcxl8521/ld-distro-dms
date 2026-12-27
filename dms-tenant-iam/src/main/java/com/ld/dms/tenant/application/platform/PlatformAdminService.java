package com.ld.dms.tenant.application.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.DataMasker;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.tenant.infrastructure.security.PasswordService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 平台超管账号管理：分页列表、新建、启停与软删除，内置防锁死保护。
 */
@Service
public class PlatformAdminService {

    private static final String ACTION_CREATE = "PLATFORM_ADMIN_CREATE";
    private static final String ACTION_STATUS_UPDATE = "PLATFORM_ADMIN_STATUS_UPDATE";
    private static final String ACTION_DELETE = "PLATFORM_ADMIN_DELETE";

    private final UserMapper userMapper;
    private final PasswordService passwordService;
    private final PiiCryptoService piiCryptoService;

    public PlatformAdminService(UserMapper userMapper,
                                PasswordService passwordService,
                                PiiCryptoService piiCryptoService) {
        this.userMapper = userMapper;
        this.passwordService = passwordService;
        this.piiCryptoService = piiCryptoService;
    }

    public PageResult<PlatformAdminView> listAdmins(PageQuery query, String keyword, UserStatus status) {
        PageQuery validated = query.validate();
        String kw = keyword == null ? null : keyword.trim();
        long total = TenantContext.runAsPlatform(() -> {
            Long count = userMapper.selectCount(platformAdminQuery(kw, status));
            return count == null ? 0L : count;
        });
        if (total == 0) {
            return new PageResult<>(List.of(), 0L, validated.pageNo(), validated.pageSize());
        }
        List<PlatformAdminView> items = TenantContext.runAsPlatform(() -> {
            // pageSize/offset 均来自已校验的整型 PageQuery，LIMIT 数值无注入面
            List<UserEntity> users = userMapper.selectList(platformAdminQuery(kw, status)
                    .orderByDesc("id")
                    .last("LIMIT " + validated.pageSize() + " OFFSET " + validated.offset()));
            return users == null ? List.<PlatformAdminView>of()
                    : users.stream().map(PlatformAdminService::toView).toList();
        });
        return new PageResult<>(items, total, validated.pageNo(), validated.pageSize());
    }

    public PlatformAdminView createAdmin(CreatePlatformAdminCommand cmd, long operatorId, String clientIp) {
        if (cmd == null || isBlank(cmd.username()) || isBlank(cmd.password())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用户名与密码不能为空");
        }
        String username = cmd.username().trim();
        UserEntity created = TenantContext.runAsPlatform(() -> {
            Long existing = userMapper.selectCount(platformAdminQuery(null, null).eq("username", username));
            if (existing != null && existing > 0) {
                throw new BusinessException(ErrorCode.USERNAME_EXISTS);
            }
            UserEntity user = new UserEntity();
            user.setTenantId(TenantContext.PLATFORM_TENANT_ID);
            user.setAccountType(AccountType.PLATFORM);
            user.setUsername(username);
            user.setPasswordHash(passwordService.encode(cmd.password()));
            user.setStatus(UserStatus.ACTIVE);
            user.setDeleteToken(0L);
            if (!isBlank(cmd.mobile())) {
                String mobile = cmd.mobile().trim();
                user.setMobileEncrypted(piiCryptoService.encrypt(mobile));
                user.setMobileHash(piiCryptoService.hmacBlindIndex(mobile));
                user.setMobileMasked(DataMasker.maskMobile(mobile));
            }
            userMapper.insert(user);
            return user;
        });
        PlatformAudit.log(ACTION_CREATE, operatorId, "USER", String.valueOf(created.getId()), "SUCCESS", clientIp,
                "username=" + username);
        return toView(created);
    }

    public PlatformAdminView updateStatus(long targetUserId, UserStatus status, long operatorId, String clientIp) {
        if (targetUserId == operatorId) {
            throw new BusinessException(ErrorCode.SELF_OPERATION_FORBIDDEN);
        }
        if (status == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "账号状态不能为空");
        }
        UserEntity updated = TenantContext.runAsPlatform(() -> {
            UserEntity target = requireAdmin(targetUserId);
            if (status == UserStatus.DISABLED) {
                ensureNotLastActiveAdmin();
            }
            target.setStatus(status);
            userMapper.updateById(target);
            return target;
        });
        if (status == UserStatus.DISABLED) {
            IamStpKit.PLATFORM.kickout(targetUserId);
        }
        PlatformAudit.log(ACTION_STATUS_UPDATE, operatorId, "USER", String.valueOf(targetUserId), "SUCCESS", clientIp,
                "status=" + status);
        return toView(updated);
    }

    public void softDelete(long targetUserId, long operatorId, String clientIp) {
        if (targetUserId == operatorId) {
            throw new BusinessException(ErrorCode.SELF_OPERATION_FORBIDDEN);
        }
        TenantContext.runAsPlatform(() -> {
            UserEntity target = requireAdmin(targetUserId);
            if (target.getStatus() == UserStatus.ACTIVE) {
                ensureNotLastActiveAdmin();
            }
            target.setDeletedAt(LocalDateTime.now());
            target.setDeleteToken(targetUserId);
            userMapper.updateById(target);
        });
        IamStpKit.PLATFORM.kickout(targetUserId);
        PlatformAudit.log(ACTION_DELETE, operatorId, "USER", String.valueOf(targetUserId), "SUCCESS", clientIp,
                "soft delete");
    }

    private UserEntity requireAdmin(long userId) {
        UserEntity user = userMapper.selectOne(new QueryWrapper<UserEntity>()
                .eq("tenant_id", TenantContext.PLATFORM_TENANT_ID)
                .eq("id", userId)
                .eq("account_type", AccountType.PLATFORM)
                .isNull("deleted_at"));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "平台管理员不存在");
        }
        return user;
    }

    private void ensureNotLastActiveAdmin() {
        Long active = userMapper.selectCount(new QueryWrapper<UserEntity>()
                .eq("tenant_id", TenantContext.PLATFORM_TENANT_ID)
                .eq("account_type", AccountType.PLATFORM)
                .eq("status", UserStatus.ACTIVE)
                .isNull("deleted_at"));
        if (active == null || active <= 1) {
            throw new BusinessException(ErrorCode.LAST_ADMIN_PROTECTED);
        }
    }

    private static QueryWrapper<UserEntity> platformAdminQuery(String keyword, UserStatus status) {
        QueryWrapper<UserEntity> wrapper = new QueryWrapper<UserEntity>()
                .eq("tenant_id", TenantContext.PLATFORM_TENANT_ID)
                .eq("account_type", AccountType.PLATFORM)
                .isNull("deleted_at");
        if (!isBlank(keyword)) {
            wrapper.like("username", keyword);
        }
        if (status != null) {
            wrapper.eq("status", status);
        }
        return wrapper;
    }

    private static PlatformAdminView toView(UserEntity user) {
        return new PlatformAdminView(user.getId(), user.getUsername(), user.getMobileMasked(),
                user.getStatus(), user.getCreatedAt());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
