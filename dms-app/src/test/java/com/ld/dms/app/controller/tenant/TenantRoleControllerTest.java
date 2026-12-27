package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.tenant.application.tenant.CreateRoleCommand;
import com.ld.dms.tenant.application.tenant.PermissionItemView;
import com.ld.dms.tenant.application.tenant.TenantRoleService;
import com.ld.dms.tenant.application.tenant.TenantRoleView;
import com.ld.dms.tenant.application.tenant.UpdateRoleCommand;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantRoleControllerTest {

    private TenantRoleService tenantRoleService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        tenantRoleService = mock(TenantRoleService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(new TenantRoleController(tenantRoleService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void listPermissionCatalogDelegates() throws Exception {
        when(tenantRoleService.listPermissionCatalog())
                .thenReturn(List.of(new PermissionItemView("iam:user:read", "查看账号", "账号与角色")));

        mockMvc.perform(get("/api/tenant/v1/roles/permissions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].code").value("iam:user:read"));
    }

    @Test
    void listRolesMapsPagingAndKeyword() throws Exception {
        TenantRoleView view = new TenantRoleView(1101L, "TENANT_ADMIN", "租户管理员",
                List.of("iam:user:read"), LocalDateTime.of(2026, 1, 1, 10, 0), LocalDateTime.of(2026, 1, 1, 10, 0));
        when(tenantRoleService.listRoles(new PageQuery(1, 20), "admin"))
                .thenReturn(new PageResult<>(List.of(view), 1L, 1, 20));

        mockMvc.perform(get("/api/tenant/v1/roles")
                        .param("pageNo", "1")
                        .param("pageSize", "20")
                        .param("keyword", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].roleCode").value("TENANT_ADMIN"));
        verify(tenantRoleService).listRoles(new PageQuery(1, 20), "admin");
    }

    @Test
    void createRoleReturnsIdAndMapsCommand() throws Exception {
        when(tenantRoleService.createRole(any(CreateRoleCommand.class), eq(10002L), eq("10.0.0.1")))
                .thenReturn(1104L);

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(post("/api/tenant/v1/roles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleCode\":\"CUSTOM\",\"roleName\":\"自定义\",\"permissionCodes\":[\"iam:user:read\"]}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.1");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1104)));

        ArgumentCaptor<CreateRoleCommand> captor = ArgumentCaptor.forClass(CreateRoleCommand.class);
        verify(tenantRoleService).createRole(captor.capture(), eq(10002L), eq("10.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(
                new CreateRoleCommand("CUSTOM", "自定义", List.of("iam:user:read")));
    }

    @Test
    void createRoleRejectsBlankCodeAndName() throws Exception {
        mockMvc.perform(post("/api/tenant/v1/roles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleCode\":\"\",\"roleName\":\"自定义\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(tenantRoleService, never()).createRole(any(), anyLong(), any());
    }

    @Test
    void updateRoleMapsCommand() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(put("/api/tenant/v1/roles/1104")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"新名称\",\"permissionCodes\":[\"order:read\"]}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.2");
                            return request;
                        }))
                .andExpect(status().isOk()));
        verify(tenantRoleService).updateRole(1104L, new UpdateRoleCommand("新名称", List.of("order:read")),
                10002L, "10.0.0.2");
    }

    @Test
    void softDeleteRoleDelegates() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(delete("/api/tenant/v1/roles/1104")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.3");
                            return request;
                        }))
                .andExpect(status().isOk()));
        verify(tenantRoleService).softDeleteRole(1104L, 10002L, "10.0.0.3");
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() {
        assertPermission("listPermissionCatalog", "iam:role:read");
        assertPermission("listRoles", "iam:role:read");
        assertPermission("createRole", "iam:role:write");
        assertPermission("updateRole", "iam:role:write");
        assertPermission("softDeleteRole", "iam:role:write");
    }

    private static void assertPermission(String methodName, String permission) {
        Method method = java.util.Arrays.stream(TenantRoleController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permission);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
