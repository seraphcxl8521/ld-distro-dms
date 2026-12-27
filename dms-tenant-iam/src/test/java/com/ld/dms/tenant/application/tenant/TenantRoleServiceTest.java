package com.ld.dms.tenant.application.tenant;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.domain.BuiltInRoleCode;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantRoleServiceTest {

    private static final long TENANT_ID = 21L;
    private static final long OPERATOR_ID = 100L;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private RoleMapper roleMapper;
    private UserRoleMapper userRoleMapper;
    private TenantRoleService service;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        roleMapper = mock(RoleMapper.class);
        userRoleMapper = mock(UserRoleMapper.class);
        service = new TenantRoleService(roleMapper, userRoleMapper, objectMapper);
        auditAppender = new ListAppender<>();
        auditAppender.start();
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).addAppender(auditAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).detachAppender(auditAppender);
        TenantContext.clear();
    }

    @Test
    void permissionCatalogComesFromTenantPermissionEnum() {
        List<PermissionItemView> catalog = service.listPermissionCatalog();

        assertThat(catalog).hasSize(TenantPermission.values().length);
        assertThat(catalog.get(0)).isEqualTo(new PermissionItemView(
                TenantPermission.TENANT_SETTING_READ.code(),
                TenantPermission.TENANT_SETTING_READ.displayName(),
                TenantPermission.TENANT_SETTING_READ.group()));
        assertThat(catalog).extracting(PermissionItemView::code)
                .containsExactlyElementsOf(TenantPermission.allCodes());
    }

    @Test
    void listRolesMapsPermissionJsonAndReturnsEmptyWhenNone() {
        RoleEntity role = new RoleEntity();
        role.setId(2L);
        role.setTenantId(TENANT_ID);
        role.setRoleCode("CUSTOM");
        role.setRoleName("自定义角色");
        role.setPermissionCodesJson("[\"order:read\",\"iam:user:read\"]");
        when(roleMapper.selectCount(any())).thenReturn(1L);
        when(roleMapper.selectList(any())).thenReturn(List.of(role));

        PageResult<TenantRoleView> page = service.listRoles(PageQuery.of(1, 20), "CUSTOM");

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.items()).singleElement().satisfies(view -> {
            assertThat(view.id()).isEqualTo(2L);
            assertThat(view.roleCode()).isEqualTo("CUSTOM");
            assertThat(view.roleName()).isEqualTo("自定义角色");
            assertThat(view.permissionCodes()).containsExactly("order:read", "iam:user:read");
        });

        when(roleMapper.selectCount(any())).thenReturn(0L);
        assertThat(service.listRoles(PageQuery.of(1, 20), null).items()).isEmpty();
        verify(roleMapper, org.mockito.Mockito.times(1)).selectList(any());
    }

    @Test
    void createRoleRejectsTenantAdminCode() {
        assertBusinessError(() -> service.createRole(
                new CreateRoleCommand(BuiltInRoleCode.TENANT_ADMIN.name(), "管理员", List.of()),
                OPERATOR_ID, "ip"), ErrorCode.ROLE_IMMUTABLE);
        verify(roleMapper, never()).insert(any(RoleEntity.class));
    }

    @Test
    void createRoleRejectsDuplicateCode() {
        when(roleMapper.selectCount(any())).thenReturn(1L);

        assertBusinessError(() -> service.createRole(
                new CreateRoleCommand("CUSTOM", "自定义", List.of("order:read")), OPERATOR_ID, "ip"),
                ErrorCode.ROLE_CODE_EXISTS);
        verify(roleMapper, never()).insert(any(RoleEntity.class));
    }

    @Test
    void createRoleRejectsInvalidPermissionCode() {
        when(roleMapper.selectCount(any())).thenReturn(0L);

        assertBusinessError(() -> service.createRole(
                new CreateRoleCommand("CUSTOM", "自定义", List.of("order:read", "not:a:permission")),
                OPERATOR_ID, "ip"), ErrorCode.BAD_REQUEST);
        verify(roleMapper, never()).insert(any(RoleEntity.class));
    }

    @Test
    void createRoleDeduplicatesPermissionsAndSerializesJson() {
        when(roleMapper.selectCount(any())).thenReturn(0L);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<RoleEntity>getArgument(0).setId(50L);
            return 1;
        }).when(roleMapper).insert(any(RoleEntity.class));

        long roleId = service.createRole(new CreateRoleCommand(" CUSTOM ", " 自定义 ",
                List.of("order:read", "iam:user:read", "order:read")), OPERATOR_ID, "10.0.0.1");

        assertThat(roleId).isEqualTo(50L);
        ArgumentCaptor<RoleEntity> captor = ArgumentCaptor.forClass(RoleEntity.class);
        verify(roleMapper).insert(captor.capture());
        RoleEntity inserted = captor.getValue();
        assertThat(inserted.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(inserted.getRoleCode()).isEqualTo("CUSTOM");
        assertThat(inserted.getRoleName()).isEqualTo("自定义");
        assertThat(inserted.getPermissionCodesJson()).isEqualTo("[\"order:read\",\"iam:user:read\"]");
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_ROLE_CREATE\"")
                .contains("\"targetId\":\"50\"");
    }

    @Test
    void updateRoleRejectsTenantAdminRoleWithImmutableError() {
        when(roleMapper.selectOne(any())).thenReturn(role(1L, BuiltInRoleCode.TENANT_ADMIN.name()));

        assertBusinessError(() -> service.updateRole(1L,
                new UpdateRoleCommand("改名", List.of("order:read")), OPERATOR_ID, "ip"), ErrorCode.ROLE_IMMUTABLE);
        verify(roleMapper, never()).update(any(), any());
    }

    @Test
    void updateRoleRejectsInvalidPermissionAndMissingRole() {
        when(roleMapper.selectOne(any())).thenReturn(role(2L, "CUSTOM"));
        assertBusinessError(() -> service.updateRole(2L,
                new UpdateRoleCommand("自定义", List.of("bad:code")), OPERATOR_ID, "ip"), ErrorCode.BAD_REQUEST);
        verify(roleMapper, never()).update(any(), any());

        when(roleMapper.selectOne(any())).thenReturn(null);
        assertBusinessError(() -> service.updateRole(404L,
                new UpdateRoleCommand("自定义", List.of("order:read")), OPERATOR_ID, "ip"), ErrorCode.NOT_FOUND);
    }

    @Test
    void updateRoleUpdatesNameAndPermissionsAndAudits() {
        when(roleMapper.selectOne(any())).thenReturn(role(2L, "CUSTOM"));

        service.updateRole(2L, new UpdateRoleCommand("新名称", List.of("order:read", "order:read")), OPERATOR_ID, "10.0.0.2");

        ArgumentCaptor<RoleEntity> captor = ArgumentCaptor.forClass(RoleEntity.class);
        verify(roleMapper).update(captor.capture(), any());
        assertThat(captor.getValue().getRoleName()).isEqualTo("新名称");
        assertThat(captor.getValue().getPermissionCodesJson()).isEqualTo("[\"order:read\"]");
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_ROLE_UPDATE\"")
                .contains("\"targetId\":\"2\"");
    }

    @Test
    void softDeleteRoleRejectsTenantAdminRole() {
        when(roleMapper.selectOne(any())).thenReturn(role(1L, BuiltInRoleCode.TENANT_ADMIN.name()));

        assertBusinessError(() -> service.softDeleteRole(1L, OPERATOR_ID, "ip"), ErrorCode.ROLE_IMMUTABLE);
        verify(roleMapper, never()).update(any(), any());
        verify(userRoleMapper, never()).delete(any());
    }

    @Test
    void softDeleteRoleMarksDeletedAndRemovesUserRoleBindings() {
        when(roleMapper.selectOne(any())).thenReturn(role(2L, "CUSTOM"));

        service.softDeleteRole(2L, OPERATOR_ID, "10.0.0.3");

        verify(roleMapper).update(isNull(), any());
        verify(userRoleMapper).delete(any());
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"TENANT_ROLE_DELETE\"")
                .contains("\"targetId\":\"2\"");
    }

    private static RoleEntity role(long id, String code) {
        RoleEntity role = new RoleEntity();
        role.setId(id);
        role.setTenantId(TENANT_ID);
        role.setRoleCode(code);
        role.setRoleName(code);
        return role;
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
