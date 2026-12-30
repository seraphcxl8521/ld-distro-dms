package com.ld.dms.tenant.application.tenant;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import cn.dev33.satoken.stp.StpInterface;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ld.dms.common.audit.SecurityAuditLogger;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantAuthServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long USER_ID = 7001L;
    private static final String USERNAME = "tenant_admin";
    private static final String RAW_PASSWORD = "S3cret!pass";

    private final PasswordService realPasswordService = new PasswordService();
    private TenantQueryFacade tenantQueryFacade;
    private LoginAttemptService loginAttemptService;
    private UserMapper userMapper;
    private StpInterface stpInterface;
    private StpInterface originalStpInterface;
    private TenantAuthService service;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    void setUp() {
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
        originalStpInterface = SaManager.getStpInterface();
        stpInterface = mock(StpInterface.class);
        SaManager.setStpInterface(stpInterface);
        when(stpInterface.getRoleList(any(), eq(IamStpKit.TYPE_TENANT))).thenReturn(List.of("OPERATOR"));
        when(stpInterface.getPermissionList(any(), eq(IamStpKit.TYPE_TENANT))).thenReturn(List.of("iam:user:read"));

        tenantQueryFacade = mock(TenantQueryFacade.class);
        loginAttemptService = mock(LoginAttemptService.class);
        userMapper = mock(UserMapper.class);
        service = new TenantAuthService(tenantQueryFacade, loginAttemptService, realPasswordService, userMapper);

        auditAppender = new ListAppender<>();
        auditAppender.start();
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).addAppender(auditAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).detachAppender(auditAppender);
        SaManager.setStpInterface(originalStpInterface);
        SaTokenContextForThreadLocalStaff.clearModelBox();
        TenantContext.clear();
    }

    @Test
    void loginSuccessIssuesTokenBindsSessionAndReturnsRolesPermissions() {
        when(tenantQueryFacade.findByCode("T001")).thenReturn(Optional.of(
                new TenantSummary(TENANT_ID, "T001", "租户一", TenantStatus.ACTIVE)));
        UserEntity user = activeUser();
        when(userMapper.selectOne(any())).thenReturn(user);

        TenantLoginResult result = service.login("T001", USERNAME, RAW_PASSWORD, "10.0.0.1");

        assertThat(result.token()).isNotBlank();
        assertThat(result.tenantId()).isEqualTo(TENANT_ID);
        assertThat(result.tenantCode()).isEqualTo("T001");
        assertThat(result.userId()).isEqualTo(USER_ID);
        assertThat(result.username()).isEqualTo(USERNAME);
        assertThat(result.roles()).containsExactly("OPERATOR");
        assertThat(result.permissions()).containsExactly("iam:user:read");

        Object sessionTenantId = IamStpKit.TENANT.getTokenSessionByToken(result.token(), false)
                .get(IamStpKit.SESSION_TENANT_ID);
        Object sessionUsername = IamStpKit.TENANT.getTokenSessionByToken(result.token(), false)
                .get(IamStpKit.SESSION_USERNAME);
        assertThat(sessionTenantId).isEqualTo(TENANT_ID);
        assertThat(sessionUsername).isEqualTo(USERNAME);
        verify(loginAttemptService).clearFailures(IamStpKit.TYPE_TENANT, TENANT_ID, USERNAME);
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_LOGIN\"")
                .contains("\"tenantId\":7")
                .contains("\"operatorId\":7001")
                .contains("\"result\":\"SUCCESS\"")
                .contains("\"clientIp\":\"10.0.0.1\"");
        IamStpKit.TENANT.kickout(USER_ID);
    }

    @Test
    void loginRejectsUnknownTenantAndSuspendedTenant() {
        when(tenantQueryFacade.findByCode("missing")).thenReturn(Optional.empty());
        when(tenantQueryFacade.findByCode("T_SUS")).thenReturn(Optional.of(
                new TenantSummary(TENANT_ID, "T_SUS", "停用租户", TenantStatus.SUSPENDED)));

        assertBusinessError(() -> service.login("missing", USERNAME, RAW_PASSWORD, "ip"), ErrorCode.INVALID_CREDENTIALS);
        assertBusinessError(() -> service.login("T_SUS", USERNAME, RAW_PASSWORD, "ip"), ErrorCode.TENANT_SUSPENDED);
        verify(userMapper, never()).selectOne(any());
    }

    @Test
    void loginRejectsLockedAccountBeforeQueryingUser() {
        when(tenantQueryFacade.findByCode("T001")).thenReturn(Optional.of(
                new TenantSummary(TENANT_ID, "T001", "租户一", TenantStatus.ACTIVE)));
        doThrow(new BusinessException(ErrorCode.ACCOUNT_LOCKED))
                .when(loginAttemptService).checkNotLocked(IamStpKit.TYPE_TENANT, TENANT_ID, USERNAME);

        assertBusinessError(() -> service.login("T001", USERNAME, RAW_PASSWORD, "ip"), ErrorCode.ACCOUNT_LOCKED);
        verify(userMapper, never()).selectOne(any());
    }

    @Test
    void loginRecordsFailureForUnknownUserOrWrongPassword() {
        when(tenantQueryFacade.findByCode("T001")).thenReturn(Optional.of(
                new TenantSummary(TENANT_ID, "T001", "租户一", TenantStatus.ACTIVE)));
        when(userMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.login("T001", USERNAME, RAW_PASSWORD, "ip"), ErrorCode.INVALID_CREDENTIALS);
        verify(loginAttemptService).recordFailure(IamStpKit.TYPE_TENANT, TENANT_ID, USERNAME);

        when(userMapper.selectOne(any())).thenReturn(activeUser());
        assertBusinessError(() -> service.login("T001", USERNAME, "wrong", "ip"), ErrorCode.INVALID_CREDENTIALS);
        verify(loginAttemptService, org.mockito.Mockito.times(2))
                .recordFailure(IamStpKit.TYPE_TENANT, TENANT_ID, USERNAME);
        verify(loginAttemptService, never()).clearFailures(anyString(), anyLong(), anyString());
    }

    @Test
    void loginRejectsDisabledAccountWithoutClearingFailures() {
        when(tenantQueryFacade.findByCode("T001")).thenReturn(Optional.of(
                new TenantSummary(TENANT_ID, "T001", "租户一", TenantStatus.ACTIVE)));
        UserEntity disabled = activeUser();
        disabled.setStatus(UserStatus.DISABLED);
        when(userMapper.selectOne(any())).thenReturn(disabled);

        assertBusinessError(() -> service.login("T001", USERNAME, RAW_PASSWORD, "ip"), ErrorCode.ACCOUNT_DISABLED);
        verify(loginAttemptService, never()).clearFailures(anyString(), anyLong(), anyString());
        assertThat(IamStpKit.TENANT.isLogin(USER_ID)).isFalse();
    }

    @Test
    void logoutInvalidatesSessionAndAudits() {
        TenantContext.setTenantId(TENANT_ID);
        IamStpKit.TENANT.login(USER_ID);

        service.logout(USER_ID, "10.0.0.2");

        assertThat(IamStpKit.TENANT.isLogin(USER_ID)).isFalse();
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_LOGOUT\"")
                .contains("\"operatorId\":7001")
                .contains("\"clientIp\":\"10.0.0.2\"");
    }

    @Test
    void currentUserReturnsMaskedMobileAndPermissionsFromBoundTenant() {
        TenantContext.setTenantId(TENANT_ID);
        when(userMapper.selectOne(any())).thenReturn(activeUser());
        when(tenantQueryFacade.getTenantBranding(TENANT_ID)).thenReturn(
                new TenantBrandingView(TENANT_ID, "领克汽车示范4S店", "/tenant-logos/tenant-1.svg", "#0f766e"));

        TenantCurrentUserView view = service.currentUser(USER_ID);

        assertThat(view.tenantId()).isEqualTo(TENANT_ID);
        assertThat(view.userId()).isEqualTo(USER_ID);
        assertThat(view.username()).isEqualTo(USERNAME);
        assertThat(view.mobileMasked()).isEqualTo("138****1234");
        assertThat(view.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(view.roles()).containsExactly("OPERATOR");
        assertThat(view.permissions()).containsExactly("iam:user:read");
        assertThat(view.tenantName()).isEqualTo("领克汽车示范4S店");
        assertThat(view.tenantLogoUrl()).isEqualTo("/tenant-logos/tenant-1.svg");
        assertThat(view.tenantThemeColor()).isEqualTo("#0f766e");
    }

    @Test
    void currentUserRequiresBoundTenantContext() {
        assertThatThrownBy(() -> service.currentUser(USER_ID)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void changePasswordRejectsWrongOldPassword() {
        TenantContext.setTenantId(TENANT_ID);
        when(userMapper.selectOne(any())).thenReturn(activeUser());

        assertBusinessError(() -> service.changePassword(USER_ID, "wrong", "NewPass!1", "ip"),
                ErrorCode.INVALID_CREDENTIALS);
        verify(userMapper, never()).updateById(any(UserEntity.class));
        verify(userMapper, never()).incrementTokenVersion(anyLong(), anyLong());
    }

    @Test
    void changePasswordUpdatesHashKicksOutAndAudits() {
        TenantContext.setTenantId(TENANT_ID);
        UserEntity user = activeUser();
        when(userMapper.selectOne(any())).thenReturn(user);
        IamStpKit.TENANT.login(USER_ID);

        service.changePassword(USER_ID, RAW_PASSWORD, "NewPass!1", "10.0.0.3");

        org.mockito.ArgumentCaptor<UserEntity> captor = org.mockito.ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).updateById(captor.capture()); // typed capture resolves overload
        assertThat(captor.getValue().getId()).isEqualTo(USER_ID);
        assertThat(realPasswordService.matches("NewPass!1", captor.getValue().getPasswordHash())).isTrue();
        assertThat(captor.getValue().getPasswordHash()).doesNotContain("NewPass!1");
        verify(userMapper).incrementTokenVersion(TENANT_ID, USER_ID);
        assertThat(IamStpKit.TENANT.isLogin(USER_ID)).isFalse();
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_CHANGE_PASSWORD\"")
                .doesNotContain("NewPass!1")
                .doesNotContain(RAW_PASSWORD);
    }

    @Test
    void changePasswordRejectsUnknownUser() {
        TenantContext.setTenantId(TENANT_ID);
        when(userMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.changePassword(USER_ID, RAW_PASSWORD, "NewPass!1", "ip"),
                ErrorCode.NOT_FOUND);
    }

    private UserEntity activeUser() {
        UserEntity user = new UserEntity();
        user.setId(USER_ID);
        user.setTenantId(TENANT_ID);
        user.setAccountType(AccountType.TENANT);
        user.setUsername(USERNAME);
        user.setPasswordHash(realPasswordService.encode(RAW_PASSWORD));
        user.setMobileMasked("138****1234");
        user.setStatus(UserStatus.ACTIVE);
        return user;
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
