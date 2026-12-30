package com.ld.dms.tenant.application.tenant;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantUserServiceTest {

    private static final long TENANT_ID = 11L;
    private static final long OPERATOR_ID = 100L;
    private static final long ADMIN_ROLE_ID = 1L;
    private static final long FINANCE_ROLE_ID = 2L;
    private static final String RAW_MOBILE = "13812341234";

    private final PiiCryptoService piiCryptoService = new PiiCryptoService("unit-test-master-key", "unit-test-hmac-salt");
    private final PasswordService passwordService = new PasswordService();
    private UserMapper userMapper;
    private RoleMapper roleMapper;
    private UserRoleMapper userRoleMapper;
    private TenantUserService service;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
        userMapper = mock(UserMapper.class);
        roleMapper = mock(RoleMapper.class);
        userRoleMapper = mock(UserRoleMapper.class);
        service = new TenantUserService(userMapper, roleMapper, userRoleMapper, passwordService, piiCryptoService);
        auditAppender = new ListAppender<>();
        auditAppender.start();
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).addAppender(auditAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).detachAppender(auditAppender);
        TenantContext.clear();
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void listUsersReturnsMaskedMobileAndBoundRoles() {
        UserEntity user = tenantUser(200L, UserStatus.ACTIVE);
        user.setMobileMasked("138****1234");
        user.setMobileEncrypted(piiCryptoService.encrypt(RAW_MOBILE));
        when(userMapper.selectCount(any())).thenReturn(1L);
        when(userMapper.selectList(any())).thenReturn(List.of(user));
        when(userRoleMapper.selectList(any())).thenReturn(List.of(binding(200L, ADMIN_ROLE_ID)));
        when(roleMapper.selectList(any())).thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())));

        PageResult<TenantUserView> page = service.listUsers(PageQuery.of(1, 20), "tenant", UserStatus.ACTIVE);

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.items()).hasSize(1);
        TenantUserView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(200L);
        assertThat(view.mobileMasked()).isEqualTo("138****1234");
        assertThat(view.roles()).extracting(TenantRoleBriefView::roleCode).containsExactly("TENANT_ADMIN");
        assertThat(view.toString()).doesNotContain(RAW_MOBILE).doesNotContain("13812341234");
    }

    @Test
    void listUsersReturnsEmptyPageWhenNoRows() {
        when(userMapper.selectCount(any())).thenReturn(0L);

        PageResult<TenantUserView> page = service.listUsers(PageQuery.of(1, 20), null, null);

        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isZero();
        verify(userMapper, never()).selectList(any());
    }

    @Test
    void listUsersRejectsInvalidPageQuery() {
        assertThatThrownBy(() -> service.listUsers(new PageQuery(0, 20), null, null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void createUserRejectsDuplicateUsername() {
        when(userMapper.selectCount(any())).thenReturn(1L);

        assertBusinessError(() -> service.createUser(
                new CreateTenantUserCommand("dup", "pass", null, List.of()), OPERATOR_ID, "ip"), ErrorCode.USERNAME_EXISTS);
        verify(userMapper, never()).insert(any(UserEntity.class));
    }

    @Test
    void createUserRejectsUnknownOrDeletedRole() {
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(roleMapper.selectList(any())).thenReturn(List.of(role(ADMIN_ROLE_ID, "OPERATOR")));

        assertBusinessError(() -> service.createUser(
                new CreateTenantUserCommand("alice", "pass", null, List.of(ADMIN_ROLE_ID, 999L)),
                OPERATOR_ID, "ip"), ErrorCode.BAD_REQUEST);
        verify(userMapper, never()).insert(any(UserEntity.class));
    }

    @Test
    void createUserEncryptsMobileStoresBlindIndexAndBindsRoles() {
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(roleMapper.selectList(any())).thenReturn(List.of(role(FINANCE_ROLE_ID, "FINANCE")));
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<UserEntity>getArgument(0).setId(500L);
            return 1;
        }).when(userMapper).insert(any(UserEntity.class));

        service.createUser(new CreateTenantUserCommand(" alice ", "InitPass!1", RAW_MOBILE,
                List.of(FINANCE_ROLE_ID, FINANCE_ROLE_ID)), OPERATOR_ID, "10.1.1.1");

        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).insert(userCaptor.capture());
        UserEntity inserted = userCaptor.getValue();
        assertThat(inserted.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(inserted.getAccountType()).isEqualTo(AccountType.TENANT);
        assertThat(inserted.getUsername()).isEqualTo("alice");
        assertThat(inserted.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(inserted.getTokenVersion()).isEqualTo(1);
        assertThat(inserted.getMobileMasked()).isEqualTo("138****1234");
        assertThat(inserted.getMobileEncrypted()).startsWith("v1:").doesNotContain(RAW_MOBILE);
        assertThat(inserted.getMobileHash()).isEqualTo(piiCryptoService.hmacBlindIndex(RAW_MOBILE));
        assertThat(passwordService.matches("InitPass!1", inserted.getPasswordHash())).isTrue();

        ArgumentCaptor<UserRoleEntity> bindingCaptor = ArgumentCaptor.forClass(UserRoleEntity.class);
        verify(userRoleMapper).insert(bindingCaptor.capture());
        assertThat(bindingCaptor.getValue().getRoleId()).isEqualTo(FINANCE_ROLE_ID);
        assertThat(bindingCaptor.getValue().getUserId()).isEqualTo(500L);

        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_USER_CREATE\"")
                .doesNotContain(RAW_MOBILE);
    }

    @Test
    void updateUserAllowsRoleChangeWhenAnotherEnabledAdminExists() {
        UserEntity target = tenantUser(300L, UserStatus.ACTIVE);
        when(userMapper.selectOne(any())).thenReturn(target);
        when(userRoleMapper.selectList(any()))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)))
                .thenReturn(List.of(binding(400L, ADMIN_ROLE_ID)));
        when(roleMapper.selectList(any()))
                .thenReturn(List.of(role(FINANCE_ROLE_ID, "FINANCE")))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())));
        when(userMapper.selectCount(any())).thenReturn(1L);

        service.updateUser(300L, new UpdateTenantUserCommand("13900001111", List.of(FINANCE_ROLE_ID)), OPERATOR_ID, "ip");

        verify(userMapper).update(isNull(), any());
        verify(userRoleMapper).delete(any());
        verify(userRoleMapper).insert(any(UserRoleEntity.class));
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_USER_UPDATE\"")
                .doesNotContain("13900001111");
    }

    @Test
    void updateUserProtectsLastEnabledTenantAdminWhenRemovingAdminRole() {
        UserEntity target = tenantUser(300L, UserStatus.ACTIVE);
        when(userMapper.selectOne(any())).thenReturn(target);
        when(userRoleMapper.selectList(any()))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)));
        when(roleMapper.selectList(any()))
                .thenReturn(List.of(role(FINANCE_ROLE_ID, "FINANCE")))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())));

        assertBusinessError(() -> service.updateUser(300L,
                new UpdateTenantUserCommand(null, List.of(FINANCE_ROLE_ID)), OPERATOR_ID, "ip"),
                ErrorCode.LAST_ADMIN_PROTECTED);
        verify(userMapper, never()).update(any(), any());
        verify(userRoleMapper, never()).delete(any());
    }

    @Test
    void updateUserProtectsLastAdminWhenOtherAdminIsDisabled() {
        UserEntity target = tenantUser(300L, UserStatus.ACTIVE);
        when(userMapper.selectOne(any())).thenReturn(target);
        when(userRoleMapper.selectList(any()))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)))
                .thenReturn(List.of(binding(400L, ADMIN_ROLE_ID)));
        when(roleMapper.selectList(any()))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())));
        when(userMapper.selectCount(any())).thenReturn(0L);

        assertBusinessError(() -> service.updateUser(300L, new UpdateTenantUserCommand(null, List.of()),
                OPERATOR_ID, "ip"), ErrorCode.LAST_ADMIN_PROTECTED);
        verify(userMapper, never()).delete(any());
    }

    @Test
    void updateUserStatusForbidsSelfOperation() {
        assertBusinessError(() -> service.updateUserStatus(OPERATOR_ID, UserStatus.DISABLED, OPERATOR_ID, "ip"),
                ErrorCode.SELF_OPERATION_FORBIDDEN);
        verify(userMapper, never()).update(any(), any());
    }

    @Test
    void updateUserStatusDisableProtectsLastAdminThenKicksOutWhenAllowed() {
        when(userMapper.selectOne(any())).thenReturn(tenantUser(300L, UserStatus.ACTIVE));
        when(userRoleMapper.selectList(any()))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)));
        when(roleMapper.selectList(any()))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())));

        assertBusinessError(() -> service.updateUserStatus(300L, UserStatus.DISABLED, OPERATOR_ID, "ip"),
                ErrorCode.LAST_ADMIN_PROTECTED);
        verify(userMapper, never()).update(any(), any());

        when(userRoleMapper.selectList(any())).thenReturn(List.of(binding(400L, ADMIN_ROLE_ID)));
        when(roleMapper.selectList(any())).thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())));
        when(userMapper.selectCount(any())).thenReturn(1L);
        IamStpKit.TENANT.login(300L);

        service.updateUserStatus(300L, UserStatus.DISABLED, OPERATOR_ID, "ip");

        verify(userMapper).update(any(), any());
        verify(userMapper).incrementTokenVersion(TENANT_ID, 300L);
        assertThat(IamStpKit.TENANT.isLogin(300L)).isFalse();
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_USER_STATUS_UPDATE\"");
    }

    @Test
    void updateUserStatusEnableDoesNotKickOut() {
        when(userMapper.selectOne(any())).thenReturn(tenantUser(300L, UserStatus.DISABLED));
        IamStpKit.TENANT.login(300L);

        service.updateUserStatus(300L, UserStatus.ACTIVE, OPERATOR_ID, "ip");

        verify(userMapper).update(any(), any());
        verify(userMapper, never()).incrementTokenVersion(anyLong(), anyLong());
        assertThat(IamStpKit.TENANT.isLogin(300L)).isTrue();
        IamStpKit.TENANT.kickout(300L);
    }

    @Test
    void softDeleteUserForbidsSelfAndProtectsLastAdmin() {
        assertBusinessError(() -> service.softDeleteUser(OPERATOR_ID, OPERATOR_ID, "ip"),
                ErrorCode.SELF_OPERATION_FORBIDDEN);

        when(userMapper.selectOne(any())).thenReturn(tenantUser(300L, UserStatus.ACTIVE));
        when(userRoleMapper.selectList(any()))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)))
                .thenReturn(List.of(binding(300L, ADMIN_ROLE_ID)));
        when(roleMapper.selectList(any()))
                .thenReturn(List.of(role(ADMIN_ROLE_ID, BuiltInRoleCode.TENANT_ADMIN.name())));

        assertBusinessError(() -> service.softDeleteUser(300L, OPERATOR_ID, "ip"), ErrorCode.LAST_ADMIN_PROTECTED);
        verify(userMapper, never()).update(any(), any());
    }

    @Test
    void softDeleteUserMarksDeletedCleansRolesAndKicksOut() {
        when(userMapper.selectOne(any())).thenReturn(tenantUser(300L, UserStatus.DISABLED));
        when(userRoleMapper.selectList(any())).thenReturn(List.of());
        IamStpKit.TENANT.login(300L);

        service.softDeleteUser(300L, OPERATOR_ID, "ip");

        verify(userMapper).update(isNull(), any());
        verify(userMapper).incrementTokenVersion(TENANT_ID, 300L);
        verify(userRoleMapper).delete(any());
        assertThat(IamStpKit.TENANT.isLogin(300L)).isFalse();
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_USER_DELETE\"");
    }

    @Test
    void resetPasswordUpdatesHashKicksOutAndAudits() {
        when(userMapper.selectOne(any())).thenReturn(tenantUser(300L, UserStatus.ACTIVE));
        IamStpKit.TENANT.login(300L);

        service.resetPassword(300L, "ResetPass!1", OPERATOR_ID, "ip");

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).update(captor.capture(), any());
        assertThat(passwordService.matches("ResetPass!1", captor.getValue().getPasswordHash())).isTrue();
        verify(userMapper).incrementTokenVersion(TENANT_ID, 300L);
        assertThat(IamStpKit.TENANT.isLogin(300L)).isFalse();
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_USER_RESET_PASSWORD\"")
                .doesNotContain("ResetPass!1");
    }

    @Test
    void decryptUserMobileReturnsPlaintextAndAuditsWithoutPlaintext() {
        UserEntity target = tenantUser(300L, UserStatus.ACTIVE);
        target.setMobileMasked("138****1234");
        target.setMobileEncrypted(piiCryptoService.encrypt(RAW_MOBILE));
        when(userMapper.selectOne(any())).thenReturn(target);

        String plain = service.decryptUserMobile(300L, OPERATOR_ID, "10.2.2.2");

        assertThat(plain).isEqualTo(RAW_MOBILE);
        assertThat(auditAppender.list).hasSize(1);
        ILoggingEvent event = auditAppender.list.get(0);
        assertThat(event.getFormattedMessage())
                .contains("\"action\":\"PII_DECRYPT_USER_MOBILE\"")
                .contains("\"result\":\"SUCCESS\"")
                .contains("\"targetId\":\"300\"")
                .contains("\"clientIp\":\"10.2.2.2\"")
                .doesNotContain(RAW_MOBILE);
    }

    @Test
    void decryptUserMobileWithoutBoundMobileReturnsBusinessError() {
        UserEntity target = tenantUser(300L, UserStatus.ACTIVE);
        target.setMobileEncrypted(null);
        when(userMapper.selectOne(any())).thenReturn(target);

        assertBusinessError(() -> service.decryptUserMobile(300L, OPERATOR_ID, "10.2.2.4"),
                ErrorCode.UNPROCESSABLE_ENTITY);
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"PII_DECRYPT_USER_MOBILE\"")
                .contains("\"result\":\"FAIL\"");
    }

    @Test
    void decryptUserMobileAuditsFailureAndDoesNotLeakPlaintext() {
        UserEntity target = tenantUser(300L, UserStatus.ACTIVE);
        target.setMobileEncrypted("v1:not-a-valid-ciphertext");
        target.setMobileMasked("138****1234");
        when(userMapper.selectOne(any())).thenReturn(target);

        assertThatThrownBy(() -> service.decryptUserMobile(300L, OPERATOR_ID, "10.2.2.3"))
                .isInstanceOf(RuntimeException.class);
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"PII_DECRYPT_USER_MOBILE\"")
                .contains("\"result\":\"FAIL\"")
                .doesNotContain(RAW_MOBILE);

        when(userMapper.selectOne(any())).thenReturn(null);
        assertBusinessError(() -> service.decryptUserMobile(404L, OPERATOR_ID, "ip"), ErrorCode.NOT_FOUND);
        assertThat(auditAppender.list).hasSize(2);
        assertThat(auditAppender.list.get(1).getFormattedMessage()).contains("\"result\":\"FAIL\"");
    }

    private static UserEntity tenantUser(long id, UserStatus status) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setTenantId(TENANT_ID);
        user.setAccountType(AccountType.TENANT);
        user.setUsername("u" + id);
        user.setStatus(status);
        user.setDeleteToken(0L);
        return user;
    }

    private static RoleEntity role(long id, String code) {
        RoleEntity role = new RoleEntity();
        role.setId(id);
        role.setTenantId(TENANT_ID);
        role.setRoleCode(code);
        role.setRoleName(code);
        return role;
    }

    private static UserRoleEntity binding(long userId, long roleId) {
        UserRoleEntity binding = new UserRoleEntity();
        binding.setTenantId(TENANT_ID);
        binding.setUserId(userId);
        binding.setRoleId(roleId);
        return binding;
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
