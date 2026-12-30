package com.ld.dms.tenant.application.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.DataMasker;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.BuiltInRoleCode;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.domain.TenantEntity;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import com.ld.dms.tenant.domain.TenantSettingValidator;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserRoleEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.common.security.PasswordService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**
 * 平台端租户生命周期与跨租户运维服务：原子开通（租户 + 配置 + 内置角色 + 初始管理员）、
 * 基础信息/状态/配置维护、密码重置与强制踢出。
 */
@Service
public class PlatformTenantService {

    private static final TenantSettingSnapshot DEFAULT_SETTING =
            new TenantSettingSnapshot(0L, false, false, 7, 2, 0L, 0, 0L);

    private static final String ACTION_CREATE = "TENANT_CREATE";
    private static final String ACTION_UPDATE = "TENANT_UPDATE";
    private static final String ACTION_STATUS_UPDATE = "TENANT_STATUS_UPDATE";
    private static final String ACTION_SETTING_UPDATE = "TENANT_SETTING_UPDATE";
    private static final String ACTION_ADMIN_PASSWORD_RESET = "TENANT_ADMIN_PASSWORD_RESET";
    private static final String ACTION_FORCE_KICKOUT = "TENANT_FORCE_KICKOUT";

    private final TenantMapper tenantMapper;
    private final TenantSettingMapper tenantSettingMapper;
    private final RoleMapper roleMapper;
    private final UserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final PasswordService passwordService;
    private final PiiCryptoService piiCryptoService;
    private final ObjectMapper objectMapper;
    private final TenantCacheService tenantCacheService;

    public PlatformTenantService(TenantMapper tenantMapper,
                                 TenantSettingMapper tenantSettingMapper,
                                 RoleMapper roleMapper,
                                 UserMapper userMapper,
                                 UserRoleMapper userRoleMapper,
                                 PasswordService passwordService,
                                 PiiCryptoService piiCryptoService,
                                 ObjectMapper objectMapper,
                                 TenantCacheService tenantCacheService) {
        this.tenantMapper = tenantMapper;
        this.tenantSettingMapper = tenantSettingMapper;
        this.roleMapper = roleMapper;
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.passwordService = passwordService;
        this.piiCryptoService = piiCryptoService;
        this.objectMapper = objectMapper;
        this.tenantCacheService = tenantCacheService;
    }

    public PageResult<TenantDetailView> listTenants(PageQuery query, String keyword, TenantStatus status) {
        PageQuery validated = query.validate();
        String kw = keyword == null ? null : keyword.trim();
        Long count = tenantMapper.selectCount(tenantQuery(kw, status));
        long total = count == null ? 0L : count;
        if (total == 0) {
            return new PageResult<>(List.of(), 0L, validated.pageNo(), validated.pageSize());
        }
        // pageSize/offset 均来自已校验的整型 PageQuery，LIMIT 数值无注入面
        List<TenantEntity> tenants = tenantMapper.selectList(tenantQuery(kw, status)
                .orderByDesc("id")
                .last("LIMIT " + validated.pageSize() + " OFFSET " + validated.offset()));
        List<TenantDetailView> items = tenants == null ? List.of()
                : tenants.stream().map(PlatformTenantService::toView).toList();
        return new PageResult<>(items, total, validated.pageNo(), validated.pageSize());
    }

    public TenantDetailView getTenantDetail(long tenantId) {
        return toView(requireTenant(tenantId));
    }

    @Transactional
    public TenantProvisionResult createTenant(CreateTenantCommand cmd, long operatorId, String clientIp) {
        if (cmd == null || isBlank(cmd.tenantCode()) || isBlank(cmd.tenantName())
                || isBlank(cmd.adminUsername()) || isBlank(cmd.adminPassword())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "租户编码、租户名称、管理员用户名与密码不能为空");
        }
        String tenantCode = cmd.tenantCode().trim();
        TenantSettingSnapshot setting = cmd.initialSetting() == null ? DEFAULT_SETTING : cmd.initialSetting();
        TenantSettingValidator.validate(setting);

        Long existing = tenantMapper.selectCount(new QueryWrapper<TenantEntity>()
                .eq("tenant_code", tenantCode)
                .isNull("deleted_at"));
        if (existing != null && existing > 0) {
            throw new BusinessException(ErrorCode.TENANT_CODE_EXISTS);
        }

        TenantEntity tenant = new TenantEntity();
        tenant.setTenantCode(tenantCode);
        tenant.setTenantName(cmd.tenantName().trim());
        tenant.setStatus(TenantStatus.ACTIVE);
        tenant.setContactName(cmd.contactName());
        if (!isBlank(cmd.contactPhone())) {
            String phone = cmd.contactPhone().trim();
            tenant.setContactPhoneEncrypted(piiCryptoService.encrypt(phone));
            tenant.setContactPhoneMasked(DataMasker.maskMobile(phone));
        }
        tenant.setDeleteToken(0L);
        tenantMapper.insert(tenant);
        long tenantId = tenant.getId();

        UserEntity admin = TenantContext.runInTenant(tenantId, () -> {
            TenantSettingEntity settingEntity = new TenantSettingEntity();
            settingEntity.setTenantId(tenantId);
            settingEntity.setAutoApproveDistributor(setting.autoApproveDistributor());
            settingEntity.setSelfPurchaseCommission(setting.selfPurchaseCommission());
            settingEntity.setSettlementWindowDays(setting.settlementWindowDays());
            settingEntity.setMaxCommissionDepth(setting.maxCommissionDepth());
            settingEntity.setWithdrawMinAmount(setting.withdrawMinAmount());
            settingEntity.setWithdrawFeeRateBps(setting.withdrawFeeRateBps());
            settingEntity.setWithdrawAutoApproveLimit(setting.withdrawAutoApproveLimit());
            settingEntity.setDeleteToken(0L);
            tenantSettingMapper.insert(settingEntity);

            long tenantAdminRoleId = 0L;
            for (BuiltInRoleCode roleCode : BuiltInRoleCode.values()) {
                RoleEntity role = new RoleEntity();
                role.setTenantId(tenantId);
                role.setRoleCode(roleCode.name());
                role.setRoleName(roleCode.roleName());
                role.setPermissionCodesJson(serializePermissions(roleCode));
                role.setDeleteToken(0L);
                roleMapper.insert(role);
                if (roleCode == BuiltInRoleCode.TENANT_ADMIN) {
                    tenantAdminRoleId = role.getId();
                }
            }

            UserEntity adminUser = new UserEntity();
            adminUser.setTenantId(tenantId);
            adminUser.setAccountType(AccountType.TENANT);
            adminUser.setUsername(cmd.adminUsername().trim());
            adminUser.setPasswordHash(passwordService.encode(cmd.adminPassword()));
            adminUser.setStatus(UserStatus.ACTIVE);
            adminUser.setTokenVersion(1);
            adminUser.setDeleteToken(0L);
            if (!isBlank(cmd.adminMobile())) {
                String mobile = cmd.adminMobile().trim();
                adminUser.setMobileEncrypted(piiCryptoService.encrypt(mobile));
                adminUser.setMobileHash(piiCryptoService.hmacBlindIndex(mobile));
                adminUser.setMobileMasked(DataMasker.maskMobile(mobile));
            }
            userMapper.insert(adminUser);

            UserRoleEntity binding = new UserRoleEntity();
            binding.setTenantId(tenantId);
            binding.setUserId(adminUser.getId());
            binding.setRoleId(tenantAdminRoleId);
            userRoleMapper.insert(binding);
            return adminUser;
        });

        PlatformAudit.log(ACTION_CREATE, operatorId, "TENANT", String.valueOf(tenantId), "SUCCESS", clientIp,
                "tenantCode=" + tenantCode + ",adminUsername=" + admin.getUsername());
        return new TenantProvisionResult(tenantId, tenantCode, tenant.getTenantName(),
                admin.getId(), admin.getUsername());
    }

    public TenantDetailView updateTenant(long tenantId, UpdateTenantCommand cmd, long operatorId, String clientIp) {
        if (cmd == null || isBlank(cmd.tenantName())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "租户名称不能为空");
        }
        TenantEntity tenant = requireTenant(tenantId);
        String tenantName = cmd.tenantName().trim();
        String encryptedPhone = null;
        String maskedPhone = null;
        if (!isBlank(cmd.contactPhone())) {
            String phone = cmd.contactPhone().trim();
            encryptedPhone = piiCryptoService.encrypt(phone);
            maskedPhone = DataMasker.maskMobile(phone);
        }
        // UpdateWrapper 显式 set，确保清空联系人手机号时也能写入 NULL（updateById 默认跳过 null 字段）
        tenantMapper.update(null, new UpdateWrapper<TenantEntity>()
                .eq("id", tenantId)
                .set("tenant_name", tenantName)
                .set("contact_name", cmd.contactName())
                .set("contact_phone_encrypted", encryptedPhone)
                .set("contact_phone_masked", maskedPhone));
        tenant.setTenantName(tenantName);
        tenant.setContactName(cmd.contactName());
        tenant.setContactPhoneEncrypted(encryptedPhone);
        tenant.setContactPhoneMasked(maskedPhone);
        tenantCacheService.evictTenant(tenantId, tenant.getTenantCode());
        PlatformAudit.log(ACTION_UPDATE, operatorId, "TENANT", String.valueOf(tenantId), "SUCCESS", clientIp,
                "tenantCode=" + tenant.getTenantCode());
        return toView(tenant);
    }

    public TenantDetailView updateTenantStatus(long tenantId, TenantStatus status, long operatorId, String clientIp) {
        if (status == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "租户状态不能为空");
        }
        TenantEntity tenant = requireTenant(tenantId);
        TenantStatus previous = tenant.getStatus();
        tenant.setStatus(status);
        tenantMapper.updateById(tenant);
        if (status == TenantStatus.SUSPENDED) {
            TenantContext.runInTenant(tenantId, () -> userMapper.incrementTenantTokenVersions(tenantId));
        }
        tenantCacheService.evictTenant(tenantId, tenant.getTenantCode());
        PlatformAudit.log(ACTION_STATUS_UPDATE, operatorId, "TENANT", String.valueOf(tenantId), "SUCCESS", clientIp,
                "status=" + previous + "->" + status);
        return toView(tenant);
    }

    public TenantSettingSnapshot getTenantSetting(long tenantId) {
        requireTenant(tenantId);
        TenantSettingEntity entity = TenantContext.runInTenant(tenantId, () ->
                tenantSettingMapper.selectOne(new QueryWrapper<TenantSettingEntity>()
                        .eq("tenant_id", tenantId)
                        .isNull("deleted_at")));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "租户配置不存在");
        }
        return toSnapshot(tenantId, entity);
    }

    public TenantSettingSnapshot updateTenantSetting(long tenantId, UpdateTenantSettingCommand cmd,
                                                     long operatorId, String clientIp) {
        requireTenant(tenantId);
        if (cmd == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "租户配置不能为空");
        }
        TenantSettingValidator.validate(cmd.settlementWindowDays(), cmd.maxCommissionDepth(),
                cmd.withdrawMinAmount(), cmd.withdrawFeeRateBps(), cmd.withdrawAutoApproveLimit());
        TenantSettingEntity entity = TenantContext.runInTenant(tenantId, () -> {
            TenantSettingEntity existing = tenantSettingMapper.selectOne(new QueryWrapper<TenantSettingEntity>()
                    .eq("tenant_id", tenantId)
                    .isNull("deleted_at"));
            if (existing == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "租户配置不存在");
            }
            existing.setAutoApproveDistributor(cmd.autoApproveDistributor());
            existing.setSelfPurchaseCommission(cmd.selfPurchaseCommission());
            existing.setSettlementWindowDays(cmd.settlementWindowDays());
            existing.setMaxCommissionDepth(cmd.maxCommissionDepth());
            existing.setWithdrawMinAmount(cmd.withdrawMinAmount());
            existing.setWithdrawFeeRateBps(cmd.withdrawFeeRateBps());
            existing.setWithdrawAutoApproveLimit(cmd.withdrawAutoApproveLimit());
            tenantSettingMapper.updateById(existing);
            return existing;
        });
        tenantCacheService.evictTenantSetting(tenantId);
        PlatformAudit.log(ACTION_SETTING_UPDATE, operatorId, "TENANT", String.valueOf(tenantId), "SUCCESS", clientIp,
                "tenantId=" + tenantId);
        return toSnapshot(tenantId, entity);
    }

    public void resetTenantAdminPassword(long tenantId, long userId, String newPassword,
                                         long operatorId, String clientIp) {
        if (newPassword == null || newPassword.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码不能为空");
        }
        requireTenant(tenantId);
        TenantContext.runInTenant(tenantId, () -> {
            UserEntity user = userMapper.selectOne(new QueryWrapper<UserEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("id", userId)
                    .isNull("deleted_at"));
            if (user == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "租户账号不存在");
            }
            user.setPasswordHash(passwordService.encode(newPassword));
            userMapper.updateById(user);
            userMapper.incrementTokenVersion(tenantId, userId);
        });
        IamStpKit.TENANT.kickout(userId);
        PlatformAudit.log(ACTION_ADMIN_PASSWORD_RESET, operatorId, "USER", String.valueOf(userId), "SUCCESS", clientIp,
                "tenantId=" + tenantId);
    }

    public int forceKickoutTenant(long tenantId, long operatorId, String clientIp) {
        requireTenant(tenantId);
        List<UserEntity> users = TenantContext.runInTenant(tenantId, () -> {
            List<UserEntity> list = userMapper.selectList(new QueryWrapper<UserEntity>()
                    .eq("tenant_id", tenantId)
                    .isNull("deleted_at"));
            if (list != null && !list.isEmpty()) {
                userMapper.incrementTenantTokenVersions(tenantId);
            }
            return list;
        });
        int count = 0;
        if (users != null) {
            for (UserEntity user : users) {
                if (user.getId() != null) {
                    IamStpKit.TENANT.kickout(user.getId());
                    count++;
                }
            }
        }
        PlatformAudit.log(ACTION_FORCE_KICKOUT, operatorId, "TENANT", String.valueOf(tenantId), "SUCCESS", clientIp,
                "kicked=" + count);
        return count;
    }

    private TenantEntity requireTenant(long tenantId) {
        TenantEntity tenant = tenantMapper.selectOne(new QueryWrapper<TenantEntity>()
                .eq("id", tenantId)
                .isNull("deleted_at"));
        if (tenant == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "租户不存在");
        }
        return tenant;
    }

    private String serializePermissions(BuiltInRoleCode roleCode) {
        List<String> codes = Arrays.stream(TenantPermission.values())
                .filter(roleCode.defaultPermissions()::contains)
                .map(TenantPermission::code)
                .toList();
        try {
            return objectMapper.writeValueAsString(codes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("角色权限序列化失败", e);
        }
    }

    private static QueryWrapper<TenantEntity> tenantQuery(String keyword, TenantStatus status) {
        QueryWrapper<TenantEntity> wrapper = new QueryWrapper<TenantEntity>().isNull("deleted_at");
        if (!isBlank(keyword)) {
            wrapper.and(q -> q.like("tenant_code", keyword).or().like("tenant_name", keyword));
        }
        if (status != null) {
            wrapper.eq("status", status);
        }
        return wrapper;
    }

    private static TenantDetailView toView(TenantEntity entity) {
        return new TenantDetailView(entity.getId(), entity.getTenantCode(), entity.getTenantName(),
                entity.getStatus(), entity.getContactName(), entity.getContactPhoneMasked(),
                entity.getCreatedAt(), entity.getUpdatedAt());
    }

    private static TenantSettingSnapshot toSnapshot(long tenantId, TenantSettingEntity entity) {
        return new TenantSettingSnapshot(
                tenantId,
                Boolean.TRUE.equals(entity.getAutoApproveDistributor()),
                Boolean.TRUE.equals(entity.getSelfPurchaseCommission()),
                entity.getSettlementWindowDays(),
                entity.getMaxCommissionDepth(),
                entity.getWithdrawMinAmount(),
                entity.getWithdrawFeeRateBps(),
                entity.getWithdrawAutoApproveLimit());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
