package com.ld.dms.tenant.infrastructure.security;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.domain.UserRoleEntity;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StpInterfaceImplTest {

    private RoleMapper roleMapper;
    private UserRoleMapper userRoleMapper;
    private StpInterfaceImpl stpInterface;

    @BeforeEach
    void setUp() {
        roleMapper = mock(RoleMapper.class);
        userRoleMapper = mock(UserRoleMapper.class);
        stpInterface = new StpInterfaceImpl(roleMapper, userRoleMapper, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void nonTenantChannelsReturnIsolatedFixedRoles() {
        assertThat(stpInterface.getRoleList(1L, IamStpKit.TYPE_PLATFORM)).containsExactly("PLATFORM_ADMIN");
        assertThat(stpInterface.getRoleList(1L, IamStpKit.TYPE_DISTRIBUTOR)).containsExactly("DISTRIBUTOR");
        assertThat(stpInterface.getPermissionList(1L, IamStpKit.TYPE_PLATFORM)).isEmpty();
        assertThat(stpInterface.getPermissionList(1L, IamStpKit.TYPE_DISTRIBUTOR)).isEmpty();
        verify(roleMapper, never()).selectList(any());
        verify(userRoleMapper, never()).selectList(any());
    }

    @Test
    void tenantAdminRoleGrantsAllPermissions() {
        TenantContext.setTenantId(7L);
        when(userRoleMapper.selectList(any())).thenReturn(List.of(binding(1001L, 1L)));
        when(roleMapper.selectList(any())).thenReturn(List.of(role(1L, "TENANT_ADMIN", "[]")));

        assertThat(stpInterface.getPermissionList(1001L, IamStpKit.TYPE_TENANT))
                .containsExactlyElementsOf(TenantPermission.allCodes());
        assertThat(stpInterface.getRoleList(1001L, IamStpKit.TYPE_TENANT)).containsExactly("TENANT_ADMIN");
    }

    @Test
    @SuppressWarnings("unchecked")
    void tenantPermissionsAreMergedAndDeduplicatedAcrossRoles() {
        TenantContext.setTenantId(7L);
        when(userRoleMapper.selectList(any())).thenReturn(List.of(binding(1001L, 1L), binding(1001L, 2L)));
        when(roleMapper.selectList(any())).thenReturn(List.of(
                role(1L, "OPERATOR", "[\"distributor:read\",\"order:read\"]"),
                role(2L, "CUSTOM", "[\"order:read\",\"export:execute\",null,\"\"]")));

        List<String> permissions = stpInterface.getPermissionList(1001L, IamStpKit.TYPE_TENANT);

        assertThat(permissions).containsExactly("distributor:read", "order:read", "export:execute");
        assertThat(stpInterface.getRoleList(1001L, IamStpKit.TYPE_TENANT)).containsExactly("OPERATOR", "CUSTOM");

        ArgumentCaptor<Wrapper<RoleEntity>> roleWrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(roleMapper, org.mockito.Mockito.atLeastOnce()).selectList(roleWrapper.capture());
        assertThat(roleWrapper.getAllValues()).allSatisfy(wrapper ->
                assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL").contains("id IN"));
    }

    @Test
    void tenantChannelWithoutContextOrBindingsReturnsEmptyPermissions() {
        when(userRoleMapper.selectList(any())).thenReturn(List.of());

        assertThat(stpInterface.getPermissionList(1001L, IamStpKit.TYPE_TENANT)).isEmpty();
        assertThat(stpInterface.getRoleList(1001L, IamStpKit.TYPE_TENANT)).isEmpty();

        TenantContext.setTenantId(7L);
        assertThat(stpInterface.getPermissionList(1001L, IamStpKit.TYPE_TENANT)).isEmpty();
    }

    @Test
    void malformedPermissionJsonIsTreatedAsNoPermission() {
        TenantContext.setTenantId(7L);
        when(userRoleMapper.selectList(any())).thenReturn(List.of(binding(1001L, 1L)));
        when(roleMapper.selectList(any())).thenReturn(List.of(role(1L, "CUSTOM", "not-json")));

        assertThat(stpInterface.getPermissionList(1001L, IamStpKit.TYPE_TENANT)).isEmpty();
    }

    private static UserRoleEntity binding(long userId, long roleId) {
        UserRoleEntity entity = new UserRoleEntity();
        entity.setUserId(userId);
        entity.setRoleId(roleId);
        return entity;
    }

    private static RoleEntity role(long id, String code, String permissionJson) {
        RoleEntity entity = new RoleEntity();
        entity.setId(id);
        entity.setRoleCode(code);
        entity.setPermissionCodesJson(permissionJson);
        return entity;
    }
}
