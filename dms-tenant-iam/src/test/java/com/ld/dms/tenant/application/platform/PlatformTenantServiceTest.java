package com.ld.dms.tenant.application.platform;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.domain.TenantEntity;
import com.ld.dms.tenant.domain.TenantSettingEntity;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlatformTenantServiceTest {

    private TenantMapper tenantMapper;
    private TenantSettingMapper tenantSettingMapper;
    private RoleMapper roleMapper;
    private UserMapper userMapper;
    private UserRoleMapper userRoleMapper;
    private PasswordService passwordService;
    private PiiCryptoService piiCryptoService;
    private TenantCacheService tenantCacheService;
    private PlatformTenantService service;

    @BeforeEach
    void setUp() {
        tenantMapper = mock(TenantMapper.class);
        tenantSettingMapper = mock(TenantSettingMapper.class);
        roleMapper = mock(RoleMapper.class);
        userMapper = mock(UserMapper.class);
        userRoleMapper = mock(UserRoleMapper.class);
        passwordService = mock(PasswordService.class);
        piiCryptoService = new PiiCryptoService("test-master-key", "test-hmac-salt");
        tenantCacheService = mock(TenantCacheService.class);
        service = new PlatformTenantService(tenantMapper, tenantSettingMapper, roleMapper, userMapper,
                userRoleMapper, passwordService, piiCryptoService, new ObjectMapper(), tenantCacheService);
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
    }

    @AfterEach
    void tearDown() {
        SaTokenContextForThreadLocalStaff.clearModelBox();
        TenantContext.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void listTenantsFiltersDeletedAndMapsPage() {
        TenantEntity tenant = tenant(7L, "T7", TenantStatus.ACTIVE);
        tenant.setContactPhoneMasked("138****1234");
        when(tenantMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        when(tenantMapper.selectList(any(Wrapper.class))).thenReturn(List.of(tenant));

        PageResult<TenantDetailView> page = service.listTenants(PageQuery.of(1, 20), "T7", TenantStatus.ACTIVE);

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.items()).extracting(TenantDetailView::tenantCode).containsExactly("T7");
        assertThat(page.items().get(0).contactPhoneMasked()).isEqualTo("138****1234");
        ArgumentCaptor<Wrapper<TenantEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(tenantMapper).selectList(captor.capture());
        assertThat(captor.getValue().getSqlSegment())
                .contains("deleted_at IS NULL").contains("tenant_code LIKE").contains("LIMIT 20 OFFSET 0");
    }

    @Test
    void getTenantDetailThrowsNotFound() {
        when(tenantMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> service.getTenantDetail(99L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void createTenantRejectsDuplicateCodeAndInvalidSetting() {
        when(tenantMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        CreateTenantCommand duplicate = new CreateTenantCommand("T7", "Tenant 7", null, null,
                "admin", "pwd", null, null);

        assertThatThrownBy(() -> service.createTenant(duplicate, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.TENANT_CODE_EXISTS);

        TenantSettingSnapshot badSetting = new TenantSettingSnapshot(0L, false, false, 0, 2, 0L, 0, 0L);
        CreateTenantCommand invalid = new CreateTenantCommand("T8", "Tenant 8", null, null,
                "admin", "pwd", null, badSetting);
        assertThatThrownBy(() -> service.createTenant(invalid, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(tenantMapper, never()).insert(any(TenantEntity.class));
    }

    @Test
    void createTenantProvisionAtomicallyInsideTenantScope() throws Exception {
        when(tenantMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        doAnswer(inv -> {
            ((TenantEntity) inv.getArgument(0)).setId(7L);
            return 1;
        }).when(tenantMapper).insert(any(TenantEntity.class));
        when(passwordService.encode("initPwd")).thenReturn("bcrypt-init");
        long[] roleIds = {100L, 200L, 300L};
        int[] roleSeq = {0};
        doAnswer(inv -> {
            RoleEntity role = inv.getArgument(0);
            assertThat(TenantContext.getTenantId()).isEqualTo(7L);
            role.setId(roleIds[roleSeq[0]++]);
            return 1;
        }).when(roleMapper).insert(any(RoleEntity.class));
        doAnswer(inv -> {
            UserEntity user = inv.getArgument(0);
            assertThat(TenantContext.getTenantId()).isEqualTo(7L);
            user.setId(900L);
            return 1;
        }).when(userMapper).insert(any(UserEntity.class));

        CreateTenantCommand cmd = new CreateTenantCommand(" T7 ", " Tenant 7 ", "Alice", "13812341234",
                " admin ", "initPwd", "13912341234", null);
        TenantProvisionResult result = service.createTenant(cmd, 1L, "1.2.3.4");

        assertThat(result).isEqualTo(new TenantProvisionResult(7L, "T7", "Tenant 7", 900L, "admin"));
        assertThat(TenantContext.getTenantId()).isNull();

        ArgumentCaptor<TenantEntity> tenantCaptor = ArgumentCaptor.forClass(TenantEntity.class);
        verify(tenantMapper).insert(tenantCaptor.capture());
        TenantEntity savedTenant = tenantCaptor.getValue();
        assertThat(savedTenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(savedTenant.getContactPhoneEncrypted()).startsWith("v1:").doesNotContain("13812341234");
        assertThat(savedTenant.getContactPhoneMasked()).isEqualTo("138****1234");

        ArgumentCaptor<TenantSettingEntity> settingCaptor = ArgumentCaptor.forClass(TenantSettingEntity.class);
        verify(tenantSettingMapper).insert(settingCaptor.capture());
        TenantSettingEntity setting = settingCaptor.getValue();
        assertThat(setting.getTenantId()).isEqualTo(7L);
        assertThat(setting.getAutoApproveDistributor()).isFalse();
        assertThat(setting.getSelfPurchaseCommission()).isFalse();
        assertThat(setting.getSettlementWindowDays()).isEqualTo(7);
        assertThat(setting.getMaxCommissionDepth()).isEqualTo(2);
        assertThat(setting.getWithdrawMinAmount()).isZero();
        assertThat(setting.getWithdrawFeeRateBps()).isZero();
        assertThat(setting.getWithdrawAutoApproveLimit()).isZero();

        ArgumentCaptor<RoleEntity> roleCaptor = ArgumentCaptor.forClass(RoleEntity.class);
        verify(roleMapper, org.mockito.Mockito.times(3)).insert(roleCaptor.capture());
        List<RoleEntity> roles = roleCaptor.getAllValues();
        assertThat(roles).extracting(RoleEntity::getRoleCode)
                .containsExactly("TENANT_ADMIN", "OPERATOR", "FINANCE");
        assertThat(roles).extracting(RoleEntity::getRoleName)
                .containsExactly("租户管理员", "运营", "财务");
        List<String> adminPermissions = new ObjectMapper().readValue(
                roles.get(0).getPermissionCodesJson(), new TypeReference<>() { });
        assertThat(adminPermissions).containsExactlyElementsOf(TenantPermission.allCodes());
        List<String> operatorPermissions = new ObjectMapper().readValue(
                roles.get(1).getPermissionCodesJson(), new TypeReference<>() { });
        assertThat(operatorPermissions).doesNotContain("pii:decrypt", "withdrawal:approve");

        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).insert(userCaptor.capture());
        UserEntity admin = userCaptor.getValue();
        assertThat(admin.getTenantId()).isEqualTo(7L);
        assertThat(admin.getAccountType()).isEqualTo(AccountType.TENANT);
        assertThat(admin.getUsername()).isEqualTo("admin");
        assertThat(admin.getPasswordHash()).isEqualTo("bcrypt-init");
        assertThat(admin.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(admin.getTokenVersion()).isEqualTo(1);
        assertThat(admin.getMobileEncrypted()).startsWith("v1:").doesNotContain("13912341234");
        assertThat(admin.getMobileHash()).isEqualTo(piiCryptoService.hmacBlindIndex("13912341234"));
        assertThat(admin.getMobileMasked()).isEqualTo("139****1234");

        ArgumentCaptor<UserRoleEntity> bindingCaptor = ArgumentCaptor.forClass(UserRoleEntity.class);
        verify(userRoleMapper).insert(bindingCaptor.capture());
        assertThat(bindingCaptor.getValue().getTenantId()).isEqualTo(7L);
        assertThat(bindingCaptor.getValue().getUserId()).isEqualTo(900L);
        assertThat(bindingCaptor.getValue().getRoleId()).isEqualTo(100L);
    }

    @Test
    void createTenantAllowsOverridingInitialSetting() {
        when(tenantMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        doAnswer(inv -> {
            ((TenantEntity) inv.getArgument(0)).setId(7L);
            return 1;
        }).when(tenantMapper).insert(any(TenantEntity.class));
        doAnswer(inv -> {
            ((RoleEntity) inv.getArgument(0)).setId(100L);
            return 1;
        }).when(roleMapper).insert(any(RoleEntity.class));
        doAnswer(inv -> {
            ((UserEntity) inv.getArgument(0)).setId(900L);
            return 1;
        }).when(userMapper).insert(any(UserEntity.class));
        TenantSettingSnapshot custom = new TenantSettingSnapshot(0L, true, true, 15, 3, 10000L, 100, 500000L);

        service.createTenant(new CreateTenantCommand("T7", "Tenant 7", null, null,
                "admin", "pwd", null, custom), 1L, "1.2.3.4");

        ArgumentCaptor<TenantSettingEntity> captor = ArgumentCaptor.forClass(TenantSettingEntity.class);
        verify(tenantSettingMapper).insert(captor.capture());
        TenantSettingEntity saved = captor.getValue();
        assertThat(saved.getAutoApproveDistributor()).isTrue();
        assertThat(saved.getSelfPurchaseCommission()).isTrue();
        assertThat(saved.getSettlementWindowDays()).isEqualTo(15);
        assertThat(saved.getMaxCommissionDepth()).isEqualTo(3);
        assertThat(saved.getWithdrawMinAmount()).isEqualTo(10000L);
        assertThat(saved.getWithdrawFeeRateBps()).isEqualTo(100);
        assertThat(saved.getWithdrawAutoApproveLimit()).isEqualTo(500000L);
    }

    @Test
    void updateTenantUpdatesFieldsEncryptsPhoneAndEvictsCache() {
        TenantEntity tenant = tenant(7L, "T7", TenantStatus.ACTIVE);
        when(tenantMapper.selectOne(any())).thenReturn(tenant);

        TenantDetailView view = service.updateTenant(7L, new UpdateTenantCommand("New Name", "Bob", "13812341234"),
                1L, "1.2.3.4");

        ArgumentCaptor<Wrapper<TenantEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(tenantMapper).update(eq(null), captor.capture());
        com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<TenantEntity> wrapper =
                (com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<TenantEntity>) captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("tenant_name").contains("contact_name")
                .contains("contact_phone_encrypted").contains("contact_phone_masked");
        assertThat(wrapper.getParamNameValuePairs().values()).contains("New Name", "Bob", "138****1234");
        assertThat(view.tenantName()).isEqualTo("New Name");
        assertThat(view.contactName()).isEqualTo("Bob");
        assertThat(view.contactPhoneMasked()).isEqualTo("138****1234");
        verify(tenantCacheService).evictTenant(7L, "T7");
    }

    @Test
    void updateTenantStatusUpdatesAndEvictsCache() {
        TenantEntity tenant = tenant(7L, "T7", TenantStatus.ACTIVE);
        when(tenantMapper.selectOne(any())).thenReturn(tenant);

        TenantDetailView view = service.updateTenantStatus(7L, TenantStatus.SUSPENDED, 1L, "1.2.3.4");

        assertThat(view.status()).isEqualTo(TenantStatus.SUSPENDED);
        verify(tenantMapper).updateById(tenant);
        verify(userMapper).incrementTenantTokenVersions(7L);
        verify(tenantCacheService).evictTenant(7L, "T7");
    }

    @Test
    void updateTenantStatusActiveDoesNotIncrementTokenVersions() {
        TenantEntity tenant = tenant(7L, "T7", TenantStatus.SUSPENDED);
        when(tenantMapper.selectOne(any())).thenReturn(tenant);

        service.updateTenantStatus(7L, TenantStatus.ACTIVE, 1L, "1.2.3.4");

        verify(userMapper, never()).incrementTenantTokenVersions(anyLong());
        verify(tenantCacheService).evictTenant(7L, "T7");
    }

    @Test
    void getTenantSettingRequiresTenantAndReturnsSnapshotInTenantScope() {
        when(tenantMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.getTenantSetting(99L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        when(tenantMapper.selectOne(any())).thenReturn(tenant(7L, "T7", TenantStatus.ACTIVE));
        TenantSettingEntity entity = new TenantSettingEntity();
        entity.setTenantId(7L);
        entity.setAutoApproveDistributor(true);
        entity.setSelfPurchaseCommission(false);
        entity.setSettlementWindowDays(10);
        entity.setMaxCommissionDepth(2);
        entity.setWithdrawMinAmount(500L);
        entity.setWithdrawFeeRateBps(50);
        entity.setWithdrawAutoApproveLimit(1000L);
        when(tenantSettingMapper.selectOne(any())).thenAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(7L);
            return entity;
        });

        TenantSettingSnapshot snapshot = service.getTenantSetting(7L);

        assertThat(snapshot).isEqualTo(new TenantSettingSnapshot(7L, true, false, 10, 2, 500L, 50, 1000L));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void updateTenantSettingValidatesThenUpdatesAndEvicts() {
        when(tenantMapper.selectOne(any())).thenReturn(tenant(7L, "T7", TenantStatus.ACTIVE));

        UpdateTenantSettingCommand invalid = new UpdateTenantSettingCommand(false, false, 7, 4, 0L, 0, 0L);
        assertThatThrownBy(() -> service.updateTenantSetting(7L, invalid, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(tenantSettingMapper, never()).selectOne(any());

        TenantSettingEntity existing = new TenantSettingEntity();
        existing.setId(11L);
        existing.setTenantId(7L);
        when(tenantSettingMapper.selectOne(any())).thenAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(7L);
            return existing;
        });
        UpdateTenantSettingCommand cmd = new UpdateTenantSettingCommand(true, true, 30, 3, 2000L, 200, 8000L);

        TenantSettingSnapshot snapshot = service.updateTenantSetting(7L, cmd, 1L, "1.2.3.4");

        assertThat(snapshot).isEqualTo(new TenantSettingSnapshot(7L, true, true, 30, 3, 2000L, 200, 8000L));
        verify(tenantSettingMapper).updateById(existing);
        verify(tenantCacheService).evictTenantSetting(7L);
    }

    @Test
    void resetTenantAdminPasswordUpdatesHashAndKicksOutTenantSession() {
        when(tenantMapper.selectOne(any())).thenReturn(tenant(7L, "T7", TenantStatus.ACTIVE));
        UserEntity user = new UserEntity();
        user.setId(900L);
        user.setTenantId(7L);
        user.setPasswordHash("old-hash");
        when(userMapper.selectOne(any())).thenAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(7L);
            return user;
        });
        when(passwordService.encode("newPwd")).thenReturn("new-hash");

        IamStpKit.TENANT.login(900L);
        service.resetTenantAdminPassword(7L, 900L, "newPwd", 1L, "1.2.3.4");

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        verify(userMapper).updateById(user);
        verify(userMapper).incrementTokenVersion(7L, 900L);
        assertThat(IamStpKit.TENANT.isLogin(900L)).isFalse();
    }

    @Test
    void forceKickoutTenantKicksAllUndeletedUsersInTenantScope() {
        when(tenantMapper.selectOne(any())).thenReturn(tenant(7L, "T7", TenantStatus.ACTIVE));
        UserEntity u1 = new UserEntity();
        u1.setId(901L);
        UserEntity u2 = new UserEntity();
        u2.setId(902L);
        when(userMapper.selectList(any())).thenAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(7L);
            return List.of(u1, u2);
        });
        IamStpKit.TENANT.login(901L);
        IamStpKit.TENANT.login(902L);
        IamStpKit.TENANT.login(903L);

        int kicked = service.forceKickoutTenant(7L, 1L, "1.2.3.4");

        assertThat(kicked).isEqualTo(2);
        verify(userMapper).incrementTenantTokenVersions(7L);
        assertThat(IamStpKit.TENANT.isLogin(901L)).isFalse();
        assertThat(IamStpKit.TENANT.isLogin(902L)).isFalse();
        assertThat(IamStpKit.TENANT.isLogin(903L)).isTrue();
        ArgumentCaptor<Wrapper<UserEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(userMapper).selectList(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL");
        IamStpKit.TENANT.logout(903L);
    }

    @Test
    void forceKickoutTenantRequiresExistingTenant() {
        when(tenantMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> service.forceKickoutTenant(99L, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(userMapper, never()).selectList(any());
        verify(userMapper, never()).incrementTenantTokenVersions(anyLong());
        verify(tenantCacheService, never()).evictTenant(anyLong(), anyString());
    }

    private static TenantEntity tenant(long id, String code, TenantStatus status) {
        TenantEntity entity = new TenantEntity();
        entity.setId(id);
        entity.setTenantCode(code);
        entity.setTenantName("Tenant " + id);
        entity.setStatus(status);
        return entity;
    }
}
