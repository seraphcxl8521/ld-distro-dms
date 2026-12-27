package com.ld.dms.tenant.application.platform;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.tenant.infrastructure.security.PasswordService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlatformAdminServiceTest {

    private UserMapper userMapper;
    private PasswordService passwordService;
    private PiiCryptoService piiCryptoService;
    private PlatformAdminService service;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        passwordService = mock(PasswordService.class);
        piiCryptoService = new PiiCryptoService("test-master-key", "test-hmac-salt");
        service = new PlatformAdminService(userMapper, passwordService, piiCryptoService);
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
    void listAdminsValidatesQueryAndReturnsMappedPage() {
        UserEntity user = admin(2L, "ops", UserStatus.ACTIVE);
        user.setMobileMasked("138****1234");
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        when(userMapper.selectList(any(Wrapper.class))).thenReturn(List.of(user));

        PageResult<PlatformAdminView> page = service.listAdmins(PageQuery.of(1, 20), " op ", UserStatus.ACTIVE);

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.items()).containsExactly(new PlatformAdminView(2L, "ops", "138****1234",
                UserStatus.ACTIVE, null));
        ArgumentCaptor<Wrapper<UserEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(userMapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertThat(sql).contains("tenant_id").contains("account_type").contains("deleted_at IS NULL")
                .contains("username LIKE").contains("status").contains("LIMIT 20 OFFSET 0");

        assertThatThrownBy(() -> service.listAdmins(new PageQuery(1, 101), null, null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void listAdminsSkipsItemQueryWhenTotalIsZero() {
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        PageResult<PlatformAdminView> page = service.listAdmins(PageQuery.of(2, 10), null, null);

        assertThat(page.items()).isEmpty();
        assertThat(page.pageNo()).isEqualTo(2);
        verify(userMapper, never()).selectList(any(Wrapper.class));
    }

    @Test
    void createAdminRejectsDuplicateUsername() {
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(1L);

        assertThatThrownBy(() -> service.createAdmin(
                new CreatePlatformAdminCommand("root", "pwd", null), 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.USERNAME_EXISTS);
        verify(userMapper, never()).insert(any(UserEntity.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void createAdminEncryptsMobileAndWritesPlatformAccount() {
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        when(passwordService.encode("pwd")).thenReturn("bcrypt-hash");
        doAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(0L);
            ((UserEntity) inv.getArgument(0)).setId(5L);
            return 1;
        }).when(userMapper).insert(any(UserEntity.class));

        PlatformAdminView view = service.createAdmin(
                new CreatePlatformAdminCommand(" ops ", "pwd", "13812341234"), 1L, "1.2.3.4");

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).insert(captor.capture());
        UserEntity saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(0L);
        assertThat(saved.getAccountType()).isEqualTo(AccountType.PLATFORM);
        assertThat(saved.getUsername()).isEqualTo("ops");
        assertThat(saved.getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(saved.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(saved.getMobileEncrypted()).startsWith("v1:").doesNotContain("13812341234");
        assertThat(saved.getMobileHash()).isEqualTo(piiCryptoService.hmacBlindIndex("13812341234"));
        assertThat(saved.getMobileMasked()).isEqualTo("138****1234");
        assertThat(view.id()).isEqualTo(5L);
        assertThat(view.mobileMasked()).isEqualTo("138****1234");
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void updateStatusForbidsSelfOperation() {
        assertThatThrownBy(() -> service.updateStatus(1L, UserStatus.DISABLED, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.SELF_OPERATION_FORBIDDEN);
        verify(userMapper, never()).updateById(any(UserEntity.class));
    }

    @Test
    void updateStatusProtectsLastActiveAdmin() {
        when(userMapper.selectOne(any())).thenReturn(admin(2L, "ops", UserStatus.ACTIVE));
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(1L);

        assertThatThrownBy(() -> service.updateStatus(2L, UserStatus.DISABLED, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.LAST_ADMIN_PROTECTED);
        verify(userMapper, never()).updateById(any(UserEntity.class));
    }

    @Test
    void updateStatusDisableUpdatesAndKicksOutTarget() {
        when(userMapper.selectOne(any())).thenReturn(admin(2L, "ops", UserStatus.ACTIVE));
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        IamStpKit.PLATFORM.login(2L);

        PlatformAdminView view = service.updateStatus(2L, UserStatus.DISABLED, 1L, "1.2.3.4");

        assertThat(view.status()).isEqualTo(UserStatus.DISABLED);
        verify(userMapper).updateById(any(UserEntity.class));
        assertThat(IamStpKit.PLATFORM.isLogin(2L)).isFalse();
    }

    @Test
    void updateStatusEnableDoesNotRequireOtherActiveAdminOrKickout() {
        when(userMapper.selectOne(any())).thenReturn(admin(2L, "ops", UserStatus.DISABLED));

        PlatformAdminView view = service.updateStatus(2L, UserStatus.ACTIVE, 1L, "1.2.3.4");

        assertThat(view.status()).isEqualTo(UserStatus.ACTIVE);
        verify(userMapper, never()).selectCount(any(Wrapper.class));
    }

    @Test
    void softDeleteForbidsSelfAndProtectsLastActiveAdmin() {
        assertThatThrownBy(() -> service.softDelete(1L, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.SELF_OPERATION_FORBIDDEN);

        when(userMapper.selectOne(any())).thenReturn(admin(2L, "ops", UserStatus.ACTIVE));
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(1L);

        assertThatThrownBy(() -> service.softDelete(2L, 1L, "1.2.3.4"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.LAST_ADMIN_PROTECTED);
        verify(userMapper, never()).updateById(any(UserEntity.class));
    }

    @Test
    void softDeleteMarksDeletedAtDeleteTokenAndKicksOut() {
        UserEntity target = admin(2L, "ops", UserStatus.ACTIVE);
        when(userMapper.selectOne(any())).thenReturn(target);
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        IamStpKit.PLATFORM.login(2L);

        service.softDelete(2L, 1L, "1.2.3.4");

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).updateById(captor.capture());
        assertThat(captor.getValue().getDeletedAt()).isNotNull();
        assertThat(captor.getValue().getDeleteToken()).isEqualTo(2L);
        assertThat(IamStpKit.PLATFORM.isLogin(2L)).isFalse();
    }

    @Test
    void softDeleteDisabledAdminSkipsLastAdminCheck() {
        when(userMapper.selectOne(any())).thenReturn(admin(2L, "ops", UserStatus.DISABLED));

        service.softDelete(2L, 1L, "1.2.3.4");

        verify(userMapper, never()).selectCount(any(Wrapper.class));
        verify(userMapper).updateById(any(UserEntity.class));
    }

    @Test
    void createAdminRequiresUsernameAndPassword() {
        assertThatThrownBy(() -> service.createAdmin(new CreatePlatformAdminCommand(" ", "pwd", null), 1L, "ip"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.createAdmin(new CreatePlatformAdminCommand("ops", "", null), 1L, "ip"))
                .isInstanceOf(BusinessException.class);
        verify(userMapper, never()).insert(any(UserEntity.class));
    }

    private static UserEntity admin(long id, String username, UserStatus status) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setTenantId(0L);
        user.setAccountType(AccountType.PLATFORM);
        user.setUsername(username);
        user.setStatus(status);
        return user;
    }
}
