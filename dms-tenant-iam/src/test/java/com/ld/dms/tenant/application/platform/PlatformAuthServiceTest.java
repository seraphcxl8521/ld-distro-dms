package com.ld.dms.tenant.application.platform;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlatformAuthServiceTest {

    private UserMapper userMapper;
    private PasswordService passwordService;
    private LoginAttemptService loginAttemptService;
    private PlatformAuthService service;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        passwordService = mock(PasswordService.class);
        loginAttemptService = mock(LoginAttemptService.class);
        service = new PlatformAuthService(userMapper, passwordService, loginAttemptService);
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
    }

    @AfterEach
    void tearDown() {
        SaTokenContextForThreadLocalStaff.clearModelBox();
        TenantContext.clear();
    }

    @Test
    void loginSuccessLogsInWritesUsernameAndClearsFailures() {
        UserEntity user = admin(10L, "root", "hash", UserStatus.ACTIVE);
        when(userMapper.selectOne(any())).thenAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(0L);
            return user;
        });
        when(passwordService.matches("secret", "hash")).thenReturn(true);

        PlatformLoginResult result = service.login("root", "secret", "1.2.3.4");

        assertThat(result.userId()).isEqualTo(10L);
        assertThat(result.username()).isEqualTo("root");
        assertThat(result.token()).isNotBlank();
        assertThat(IamStpKit.PLATFORM.isLogin(10L)).isTrue();
        assertThat(IamStpKit.PLATFORM.getTokenSession().get(IamStpKit.SESSION_USERNAME)).isEqualTo("root");
        verify(loginAttemptService).checkNotLocked("platform", 0L, "root");
        verify(loginAttemptService).clearFailures("platform", 0L, "root");
        verify(loginAttemptService, never()).recordFailure(anyString(), anyLong(), anyString());
        assertThat(TenantContext.getTenantId()).isNull();
        IamStpKit.PLATFORM.logout();
    }

    @Test
    void loginWrongPasswordOrMissingUserRecordsFailureAndThrowsInvalidCredentials() {
        when(userMapper.selectOne(any())).thenReturn(admin(10L, "root", "hash", UserStatus.ACTIVE), (UserEntity) null);
        when(passwordService.matches(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.login("root", "bad", "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        assertThatThrownBy(() -> service.login("ghost", "bad", "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);

        verify(loginAttemptService, org.mockito.Mockito.times(2)).recordFailure(eq("platform"), eq(0L), anyString());
        verify(loginAttemptService, never()).clearFailures(anyString(), anyLong(), anyString());
        assertThat(IamStpKit.PLATFORM.isLogin(10L)).isFalse();
    }

    @Test
    void loginDisabledAccountThrowsAccountDisabledWithoutClearingFailures() {
        when(userMapper.selectOne(any())).thenReturn(admin(10L, "root", "hash", UserStatus.DISABLED));
        when(passwordService.matches("secret", "hash")).thenReturn(true);

        assertThatThrownBy(() -> service.login("root", "secret", "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_DISABLED);
        verify(loginAttemptService, never()).clearFailures(anyString(), anyLong(), anyString());
    }

    @Test
    void loginLockedAccountFailsBeforeQueryingUser() {
        org.mockito.Mockito.doThrow(new BusinessException(ErrorCode.ACCOUNT_LOCKED))
                .when(loginAttemptService).checkNotLocked("platform", 0L, "root");

        assertThatThrownBy(() -> service.login("root", "secret", "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);
        verify(userMapper, never()).selectOne(any());
    }

    @Test
    void logoutCallsPlatformLogout() {
        IamStpKit.PLATFORM.login(10L);
        assertThat(IamStpKit.PLATFORM.isLogin(10L)).isTrue();

        service.logout(10L, "1.2.3.4");

        assertThat(IamStpKit.PLATFORM.isLogin(10L)).isFalse();
    }

    @Test
    void currentAdminReturnsMaskedViewAndNotFoundWhenMissing() {
        UserEntity user = admin(10L, "root", "hash", UserStatus.ACTIVE);
        user.setMobileMasked("138****1234");
        user.setCreatedAt(LocalDateTime.of(2026, 1, 2, 3, 4));
        when(userMapper.selectOne(any())).thenReturn(user, (UserEntity) null);

        PlatformAdminView view = service.currentAdmin(10L);

        assertThat(view).isEqualTo(new PlatformAdminView(10L, "root", "138****1234", UserStatus.ACTIVE,
                LocalDateTime.of(2026, 1, 2, 3, 4)));
        assertThatThrownBy(() -> service.currentAdmin(99L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    @SuppressWarnings("unchecked")
    void changePasswordRejectsWrongOldPasswordAndUpdatesHashOnSuccess() {
        UserEntity user = admin(10L, "root", "old-hash", UserStatus.ACTIVE);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(passwordService.matches("wrong", "old-hash")).thenReturn(false);
        when(passwordService.matches("old", "old-hash")).thenReturn(true);
        when(passwordService.encode("new")).thenReturn("new-hash");

        assertThatThrownBy(() -> service.changePassword(10L, "wrong", "new", "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        verify(userMapper, never()).updateById(any(UserEntity.class));

        IamStpKit.PLATFORM.login(10L);
        service.changePassword(10L, "old", "new", "1.2.3.4");

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).updateById(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("new-hash");
        assertThat(IamStpKit.PLATFORM.isLogin(10L)).isFalse();
        verify(userMapper, org.mockito.Mockito.times(2)).selectOne(any(Wrapper.class));
    }

    private static UserEntity admin(long id, String username, String hash, UserStatus status) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setTenantId(0L);
        user.setAccountType(AccountType.PLATFORM);
        user.setUsername(username);
        user.setPasswordHash(hash);
        user.setStatus(status);
        return user;
    }
}
