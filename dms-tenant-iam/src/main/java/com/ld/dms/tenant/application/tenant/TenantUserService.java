package com.ld.dms.tenant.application.tenant;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.DataMasker;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.BuiltInRoleCode;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserRoleEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.common.security.PasswordService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 租户端运营账号管理：全部操作运行在当前已绑定的 TenantContext 下，列表仅返回脱敏手机号。
 */
@Service
public class TenantUserService {

    private static final String TARGET_USER = "USER";
    private static final String ACTION_CREATE = "TENANT_USER_CREATE";
    private static final String ACTION_UPDATE = "TENANT_USER_UPDATE";
    private static final String ACTION_STATUS_UPDATE = "TENANT_USER_STATUS_UPDATE";
    private static final String ACTION_DELETE = "TENANT_USER_DELETE";
    private static final String ACTION_RESET_PASSWORD = "TENANT_USER_RESET_PASSWORD";
    private static final String ACTION_DECRYPT_MOBILE = "PII_DECRYPT_USER_MOBILE";

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final PasswordService passwordService;
    private final PiiCryptoService piiCryptoService;

    public TenantUserService(UserMapper userMapper,
                             RoleMapper roleMapper,
                             UserRoleMapper userRoleMapper,
                             PasswordService passwordService,
                             PiiCryptoService piiCryptoService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.passwordService = passwordService;
        this.piiCryptoService = piiCryptoService;
    }

    public PageResult<TenantUserView> listUsers(PageQuery query, String keyword, UserStatus status) {
        PageQuery page = query.validate();
        long tenantId = TenantContext.requireTenantId();
        QueryWrapper<UserEntity> wrapper = new QueryWrapper<UserEntity>()
                .eq("tenant_id", tenantId)
                .eq("account_type", AccountType.TENANT)
                .isNull("deleted_at")
                .eq(status != null, "status", status);
        if (keyword != null && !keyword.isBlank()) {
            String trimmed = keyword.trim();
            wrapper.and(w -> w.like("username", trimmed).or().eq("mobile_hash", piiCryptoService.hmacBlindIndex(trimmed)));
        }
        wrapper.orderByDesc("created_at").orderByDesc("id");
        Long total = userMapper.selectCount(wrapper);
        long totalCount = total == null ? 0L : total;
        if (totalCount == 0) {
            return new PageResult<>(List.of(), 0L, page.pageNo(), page.pageSize());
        }
        QueryWrapper<UserEntity> pageWrapper = wrapper.clone();
        pageWrapper.last("LIMIT " + page.offset() + ", " + page.pageSize());
        List<UserEntity> users = userMapper.selectList(pageWrapper);
        if (users == null || users.isEmpty()) {
            return new PageResult<>(List.of(), totalCount, page.pageNo(), page.pageSize());
        }
        Map<Long, List<TenantRoleBriefView>> rolesByUser = loadRoleBriefsByUser(tenantId, users);
        List<TenantUserView> items = users.stream()
                .map(user -> new TenantUserView(
                        user.getId(),
                        user.getUsername(),
                        user.getMobileMasked(),
                        user.getStatus(),
                        rolesByUser.getOrDefault(user.getId(), List.of()),
                        user.getCreatedAt(),
                        user.getUpdatedAt()))
                .toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    @Transactional
    public long createUser(CreateTenantUserCommand cmd, long operatorId, String clientIp) {
        if (cmd == null || cmd.username() == null || cmd.username().isBlank()
                || cmd.password() == null || cmd.password().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用户名与密码不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        String username = cmd.username().trim();
        Long exists = userMapper.selectCount(new QueryWrapper<UserEntity>()
                .eq("tenant_id", tenantId)
                .eq("username", username)
                .isNull("deleted_at"));
        if (exists != null && exists > 0) {
            throw new BusinessException(ErrorCode.USERNAME_EXISTS);
        }
        List<Long> roleIds = normalizeRoleIds(cmd.roleIds());
        if (!roleIds.isEmpty()) {
            loadExistingRoles(tenantId, roleIds);
        }

        UserEntity user = new UserEntity();
        user.setTenantId(tenantId);
        user.setAccountType(AccountType.TENANT);
        user.setUsername(username);
        user.setPasswordHash(passwordService.encode(cmd.password()));
        applyMobile(user, cmd.mobile());
        user.setStatus(UserStatus.ACTIVE);
        user.setTokenVersion(1);
        user.setDeletedAt(null);
        user.setDeleteToken(0L);
        userMapper.insert(user);

        insertUserRoles(tenantId, user.getId(), roleIds);
        TenantAudit.log(tenantId, operatorId, ACTION_CREATE, TARGET_USER, String.valueOf(user.getId()),
                TenantAudit.RESULT_SUCCESS, clientIp, "roleIds=" + roleIds);
        return user.getId();
    }

    @Transactional
    public void updateUser(long userId, UpdateTenantUserCommand cmd, long operatorId, String clientIp) {
        if (cmd == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "更新命令不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        UserEntity target = requireTenantUser(tenantId, userId);

        List<Long> newRoleIds = normalizeRoleIds(cmd.roleIds());
        List<RoleEntity> newRoles = newRoleIds.isEmpty() ? List.of() : loadExistingRoles(tenantId, newRoleIds);

        Set<Long> currentRoleIds = loadBoundRoleIds(tenantId, userId);
        boolean wasTenantAdmin = loadRolesByIds(tenantId, currentRoleIds).stream()
                .anyMatch(role -> BuiltInRoleCode.TENANT_ADMIN.name().equals(role.getRoleCode()));
        boolean remainsTenantAdmin = newRoles.stream()
                .anyMatch(role -> BuiltInRoleCode.TENANT_ADMIN.name().equals(role.getRoleCode()));
        if (wasTenantAdmin && !remainsTenantAdmin) {
            assertAnotherEnabledTenantAdmin(tenantId, userId);
        }

        if (cmd.mobile() != null) {
            UpdateWrapper<UserEntity> wrapper = new UpdateWrapper<UserEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("id", target.getId())
                    .isNull("deleted_at");
            if (cmd.mobile().isBlank()) {
                wrapper.set("mobile_encrypted", null)
                        .set("mobile_hash", null)
                        .set("mobile_masked", null);
            } else {
                wrapper.set("mobile_encrypted", piiCryptoService.encrypt(cmd.mobile()))
                        .set("mobile_hash", piiCryptoService.hmacBlindIndex(cmd.mobile()))
                        .set("mobile_masked", DataMasker.maskMobile(cmd.mobile()));
            }
            userMapper.update(null, wrapper);
        }

        userRoleMapper.delete(new QueryWrapper<UserRoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("user_id", userId));
        insertUserRoles(tenantId, userId, newRoleIds);
        TenantAudit.log(tenantId, operatorId, ACTION_UPDATE, TARGET_USER, String.valueOf(userId),
                TenantAudit.RESULT_SUCCESS, clientIp, "roleIds=" + newRoleIds);
    }

    @Transactional
    public void updateUserStatus(long userId, UserStatus status, long operatorId, String clientIp) {
        if (status == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "账号状态不能为空");
        }
        if (userId == operatorId) {
            throw new BusinessException(ErrorCode.SELF_OPERATION_FORBIDDEN);
        }
        long tenantId = TenantContext.requireTenantId();
        UserEntity target = requireTenantUser(tenantId, userId);
        if (status == UserStatus.DISABLED && target.getStatus() == UserStatus.ACTIVE
                && hasTenantAdminRole(tenantId, userId)) {
            assertAnotherEnabledTenantAdmin(tenantId, userId);
        }

        UserEntity update = new UserEntity();
        update.setStatus(status);
        userMapper.update(update, new UpdateWrapper<UserEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", userId)
                .isNull("deleted_at"));
        if (status == UserStatus.DISABLED) {
            userMapper.incrementTokenVersion(tenantId, userId);
            IamStpKit.TENANT.kickout(userId);
        }
        TenantAudit.log(tenantId, operatorId, ACTION_STATUS_UPDATE, TARGET_USER, String.valueOf(userId),
                TenantAudit.RESULT_SUCCESS, clientIp, "status=" + status);
    }

    @Transactional
    public void softDeleteUser(long userId, long operatorId, String clientIp) {
        if (userId == operatorId) {
            throw new BusinessException(ErrorCode.SELF_OPERATION_FORBIDDEN);
        }
        long tenantId = TenantContext.requireTenantId();
        UserEntity target = requireTenantUser(tenantId, userId);
        if (target.getStatus() == UserStatus.ACTIVE && hasTenantAdminRole(tenantId, userId)) {
            assertAnotherEnabledTenantAdmin(tenantId, userId);
        }

        userMapper.incrementTokenVersion(tenantId, userId);
        LocalDateTime now = LocalDateTime.now();
        userMapper.update(null, new UpdateWrapper<UserEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", userId)
                .isNull("deleted_at")
                .set("deleted_at", now)
                .set("delete_token", userId));
        userRoleMapper.delete(new QueryWrapper<UserRoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("user_id", userId));
        IamStpKit.TENANT.kickout(userId);
        TenantAudit.log(tenantId, operatorId, ACTION_DELETE, TARGET_USER, String.valueOf(userId),
                TenantAudit.RESULT_SUCCESS, clientIp, null);
    }

    @Transactional
    public void resetPassword(long userId, String newPassword, long operatorId, String clientIp) {
        if (newPassword == null || newPassword.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        requireTenantUser(tenantId, userId);

        UserEntity update = new UserEntity();
        update.setPasswordHash(passwordService.encode(newPassword));
        userMapper.update(update, new UpdateWrapper<UserEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", userId)
                .isNull("deleted_at"));
        userMapper.incrementTokenVersion(tenantId, userId);
        IamStpKit.TENANT.kickout(userId);
        TenantAudit.log(tenantId, operatorId, ACTION_RESET_PASSWORD, TARGET_USER, String.valueOf(userId),
                TenantAudit.RESULT_SUCCESS, clientIp, null);
    }

    public String decryptUserMobile(long userId, long operatorId, String clientIp) {
        long tenantId = TenantContext.requireTenantId();
        try {
            UserEntity target = TenantContext.runInTenant(tenantId, () -> userMapper.selectOne(
                    new QueryWrapper<UserEntity>()
                            .eq("tenant_id", tenantId)
                            .eq("id", userId)
                            .eq("account_type", AccountType.TENANT)
                            .isNull("deleted_at")));
            if (target == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
            }
            if (target.getMobileEncrypted() == null || target.getMobileEncrypted().isBlank()) {
                throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "该运营账号未绑定手机号");
            }
            String plainMobile = piiCryptoService.decrypt(target.getMobileEncrypted());
            TenantAudit.log(tenantId, operatorId, ACTION_DECRYPT_MOBILE, TARGET_USER, String.valueOf(userId),
                    TenantAudit.RESULT_SUCCESS, clientIp, "mobileMasked=" + target.getMobileMasked());
            return plainMobile;
        } catch (RuntimeException e) {
            TenantAudit.log(tenantId, operatorId, ACTION_DECRYPT_MOBILE, TARGET_USER, String.valueOf(userId),
                    TenantAudit.RESULT_FAIL, clientIp, "error=" + e.getClass().getSimpleName());
            throw e;
        }
    }

    private UserEntity requireTenantUser(long tenantId, long userId) {
        UserEntity user = TenantContext.runInTenant(tenantId, () -> userMapper.selectOne(
                new QueryWrapper<UserEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", userId)
                        .eq("account_type", AccountType.TENANT)
                        .isNull("deleted_at")));
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        return user;
    }

    private void applyMobile(UserEntity user, String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return;
        }
        user.setMobileEncrypted(piiCryptoService.encrypt(mobile));
        user.setMobileHash(piiCryptoService.hmacBlindIndex(mobile));
        user.setMobileMasked(DataMasker.maskMobile(mobile));
    }

    private static List<Long> normalizeRoleIds(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (Long roleId : roleIds) {
            if (roleId == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "角色 ID 不能为空");
            }
            distinct.add(roleId);
        }
        return List.copyOf(distinct);
    }

    private List<RoleEntity> loadExistingRoles(long tenantId, Collection<Long> roleIds) {
        List<RoleEntity> roles = loadRolesByIds(tenantId, roleIds);
        if (roles.size() != roleIds.size()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "角色不存在或已删除");
        }
        return roles;
    }

    private List<RoleEntity> loadRolesByIds(long tenantId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        List<RoleEntity> roles = roleMapper.selectList(new QueryWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .in("id", roleIds)
                .isNull("deleted_at"));
        return roles == null ? List.of() : roles;
    }

    private Set<Long> loadBoundRoleIds(long tenantId, long userId) {
        List<UserRoleEntity> bindings = userRoleMapper.selectList(new QueryWrapper<UserRoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("user_id", userId));
        Set<Long> roleIds = new LinkedHashSet<>();
        if (bindings != null) {
            for (UserRoleEntity binding : bindings) {
                if (binding.getRoleId() != null) {
                    roleIds.add(binding.getRoleId());
                }
            }
        }
        return roleIds;
    }

    private boolean hasTenantAdminRole(long tenantId, long userId) {
        return loadRolesByIds(tenantId, loadBoundRoleIds(tenantId, userId)).stream()
                .anyMatch(role -> BuiltInRoleCode.TENANT_ADMIN.name().equals(role.getRoleCode()));
    }

    private void assertAnotherEnabledTenantAdmin(long tenantId, long excludeUserId) {
        List<RoleEntity> adminRoles = roleMapper.selectList(new QueryWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("role_code", BuiltInRoleCode.TENANT_ADMIN.name())
                .isNull("deleted_at"));
        if (adminRoles == null || adminRoles.isEmpty()) {
            throw new BusinessException(ErrorCode.LAST_ADMIN_PROTECTED);
        }
        Set<Long> adminRoleIds = new LinkedHashSet<>();
        for (RoleEntity role : adminRoles) {
            adminRoleIds.add(role.getId());
        }
        List<UserRoleEntity> bindings = userRoleMapper.selectList(new QueryWrapper<UserRoleEntity>()
                .eq("tenant_id", tenantId)
                .in("role_id", adminRoleIds));
        Set<Long> otherAdminUserIds = new HashSet<>();
        if (bindings != null) {
            for (UserRoleEntity binding : bindings) {
                if (binding.getUserId() != null && binding.getUserId() != excludeUserId) {
                    otherAdminUserIds.add(binding.getUserId());
                }
            }
        }
        if (otherAdminUserIds.isEmpty()) {
            throw new BusinessException(ErrorCode.LAST_ADMIN_PROTECTED);
        }
        Long enabledCount = userMapper.selectCount(new QueryWrapper<UserEntity>()
                .eq("tenant_id", tenantId)
                .in("id", otherAdminUserIds)
                .eq("account_type", AccountType.TENANT)
                .eq("status", UserStatus.ACTIVE)
                .isNull("deleted_at"));
        if (enabledCount == null || enabledCount == 0) {
            throw new BusinessException(ErrorCode.LAST_ADMIN_PROTECTED);
        }
    }

    private void insertUserRoles(long tenantId, long userId, List<Long> roleIds) {
        for (Long roleId : roleIds) {
            UserRoleEntity binding = new UserRoleEntity();
            binding.setTenantId(tenantId);
            binding.setUserId(userId);
            binding.setRoleId(roleId);
            userRoleMapper.insert(binding);
        }
    }

    private Map<Long, List<TenantRoleBriefView>> loadRoleBriefsByUser(long tenantId, List<UserEntity> users) {
        List<Long> userIds = users.stream().map(UserEntity::getId).filter(Objects::nonNull).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<UserRoleEntity> bindings = userRoleMapper.selectList(new QueryWrapper<UserRoleEntity>()
                .eq("tenant_id", tenantId)
                .in("user_id", userIds));
        if (bindings == null || bindings.isEmpty()) {
            return Map.of();
        }
        Set<Long> roleIds = new LinkedHashSet<>();
        for (UserRoleEntity binding : bindings) {
            if (binding.getRoleId() != null) {
                roleIds.add(binding.getRoleId());
            }
        }
        Map<Long, RoleEntity> rolesById = new LinkedHashMap<>();
        for (RoleEntity role : loadRolesByIds(tenantId, roleIds)) {
            rolesById.put(role.getId(), role);
        }
        Map<Long, List<TenantRoleBriefView>> result = new LinkedHashMap<>();
        for (UserRoleEntity binding : bindings) {
            RoleEntity role = rolesById.get(binding.getRoleId());
            if (role == null || binding.getUserId() == null) {
                continue;
            }
            result.computeIfAbsent(binding.getUserId(), key -> new ArrayList<>())
                    .add(new TenantRoleBriefView(role.getId(), role.getRoleCode(), role.getRoleName()));
        }
        return result;
    }
}
