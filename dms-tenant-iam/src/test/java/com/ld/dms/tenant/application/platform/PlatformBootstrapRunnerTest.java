package com.ld.dms.tenant.application.platform;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.domain.AccountType;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.security.PasswordService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlatformBootstrapRunnerTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void skipsWhenUsernameOrPasswordBlank() {
        UserMapper userMapper = mock(UserMapper.class);
        PasswordService passwordService = mock(PasswordService.class);

        new PlatformBootstrapRunner(userMapper, passwordService, "", "pwd").run(null);
        new PlatformBootstrapRunner(userMapper, passwordService, "root", " ").run(null);
        new PlatformBootstrapRunner(userMapper, passwordService, null, null).run(null);

        verify(userMapper, never()).selectCount(any());
        verify(userMapper, never()).insert(any(UserEntity.class));
    }

    @Test
    void skipsWhenAnyPlatformAccountAlreadyExists() {
        UserMapper userMapper = mock(UserMapper.class);
        PasswordService passwordService = mock(PasswordService.class);
        when(userMapper.selectCount(any(Wrapper.class))).thenAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(0L);
            return 1L;
        });

        new PlatformBootstrapRunner(userMapper, passwordService, "root", "pwd").run(null);

        verify(userMapper, never()).insert(any(UserEntity.class));
        verify(passwordService, never()).encode(any());
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void createsFirstPlatformAdminWhenNoneExists() {
        UserMapper userMapper = mock(UserMapper.class);
        PasswordService passwordService = mock(PasswordService.class);
        when(userMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        when(passwordService.encode("initPwd")).thenReturn("bcrypt-hash");
        doAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(0L);
            ((UserEntity) inv.getArgument(0)).setId(1L);
            return 1;
        }).when(userMapper).insert(any(UserEntity.class));

        new PlatformBootstrapRunner(userMapper, passwordService, " root ", "initPwd").run(null);

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userMapper).insert(captor.capture());
        UserEntity saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(0L);
        assertThat(saved.getAccountType()).isEqualTo(AccountType.PLATFORM);
        assertThat(saved.getUsername()).isEqualTo("root");
        assertThat(saved.getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(saved.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(saved.getDeleteToken()).isEqualTo(0L);
        assertThat(TenantContext.getTenantId()).isNull();

        ArgumentCaptor<Wrapper<UserEntity>> query = ArgumentCaptor.forClass(Wrapper.class);
        verify(userMapper).selectCount(query.capture());
        assertThat(query.getValue().getSqlSegment())
                .contains("account_type").contains("deleted_at IS NULL");
    }
}
