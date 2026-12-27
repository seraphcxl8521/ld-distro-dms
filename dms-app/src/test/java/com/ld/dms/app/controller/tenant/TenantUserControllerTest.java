package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.tenant.application.tenant.CreateTenantUserCommand;
import com.ld.dms.tenant.application.tenant.TenantUserService;
import com.ld.dms.tenant.application.tenant.TenantUserView;
import com.ld.dms.tenant.application.tenant.UpdateTenantUserCommand;
import com.ld.dms.tenant.domain.UserStatus;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantUserControllerTest {

    private TenantUserService tenantUserService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        tenantUserService = mock(TenantUserService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(new TenantUserController(tenantUserService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
    }

    @Test
    void listUsersMapsPagingKeywordAndStatus() throws Exception {
        TenantUserView view = new TenantUserView(10002L, "demo_admin", "138****0001", UserStatus.ACTIVE,
                List.of(), LocalDateTime.of(2026, 1, 1, 10, 0), LocalDateTime.of(2026, 1, 1, 10, 0));
        when(tenantUserService.listUsers(new PageQuery(2, 10), "demo", UserStatus.ACTIVE))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        mockMvc.perform(get("/api/tenant/v1/users")
                        .param("pageNo", "2")
                        .param("pageSize", "10")
                        .param("keyword", "demo")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].username").value("demo_admin"));
        verify(tenantUserService).listUsers(new PageQuery(2, 10), "demo", UserStatus.ACTIVE);
    }

    @Test
    void createUserReturnsIdAndMapsCommand() throws Exception {
        when(tenantUserService.createUser(any(CreateTenantUserCommand.class), eq(10002L), eq("10.0.0.1")))
                .thenReturn(10003L);

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(post("/api/tenant/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"operator_1\",\"password\":\"pass-1\",\"mobile\":\"13800000001\",\"roleIds\":[1102]}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.1");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(10003)));

        ArgumentCaptor<CreateTenantUserCommand> captor = ArgumentCaptor.forClass(CreateTenantUserCommand.class);
        verify(tenantUserService).createUser(captor.capture(), eq(10002L), eq("10.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(
                new CreateTenantUserCommand("operator_1", "pass-1", "13800000001", List.of(1102L)));
    }

    @Test
    void createUserRejectsInvalidMobile() throws Exception {
        mockMvc.perform(post("/api/tenant/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"operator_1\",\"password\":\"pass-1\",\"mobile\":\"12345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        verify(tenantUserService, never()).createUser(any(), anyLong(), anyString());
    }

    @Test
    void updateUserMapsMobileAndRoles() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(put("/api/tenant/v1/users/10003")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mobile\":\"\",\"roleIds\":[1101,1102]}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.4");
                            return request;
                        }))
                .andExpect(status().isOk()));
        verify(tenantUserService).updateUser(10003L, new UpdateTenantUserCommand("", List.of(1101L, 1102L)),
                10002L, "10.0.0.4");
    }

    @Test
    void updateUserStatusDelegates() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(patch("/api/tenant/v1/users/10003/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.5");
                            return request;
                        }))
                .andExpect(status().isOk()));
        verify(tenantUserService).updateUserStatus(10003L, UserStatus.DISABLED, 10002L, "10.0.0.5");
    }

    @Test
    void updateUserStatusRejectsMissingStatus() throws Exception {
        mockMvc.perform(patch("/api/tenant/v1/users/10003/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verify(tenantUserService, never()).updateUserStatus(anyLong(), any(), anyLong(), anyString());
    }

    @Test
    void softDeleteUserDelegates() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(delete("/api/tenant/v1/users/10003")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.6");
                            return request;
                        }))
                .andExpect(status().isOk()));
        verify(tenantUserService).softDeleteUser(10003L, 10002L, "10.0.0.6");
    }

    @Test
    void resetPasswordDelegates() throws Exception {
        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(post("/api/tenant/v1/users/10003/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"reset-pass\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.7");
                            return request;
                        }))
                .andExpect(status().isOk()));
        verify(tenantUserService).resetPassword(10003L, "reset-pass", 10002L, "10.0.0.7");
    }

    @Test
    void decryptMobileReturnsPlainMobileMap() throws Exception {
        when(tenantUserService.decryptUserMobile(10003L, 10002L, "10.0.0.8")).thenReturn("13800000001");

        TenantControllerTestSupport.withLogin(10002L, () -> mockMvc.perform(get("/api/tenant/v1/users/10003/mobile")
                        .with(request -> {
                            request.setRemoteAddr("10.0.0.8");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mobile").value("13800000001")));
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() throws Exception {
        assertPermission("listUsers", "iam:user:read");
        assertPermission("createUser", "iam:user:write");
        assertPermission("updateUser", "iam:user:write");
        assertPermission("updateUserStatus", "iam:user:write");
        assertPermission("softDeleteUser", "iam:user:write");
        assertPermission("resetPassword", "iam:user:write");
        assertPermission("decryptUserMobile", "pii:decrypt");
        assertThat(TenantUserController.class.getMethod("listUsers", Integer.class, Integer.class, String.class, UserStatus.class))
                .isNotNull();
    }

    private static void assertPermission(String methodName, String permission) throws Exception {
        Method method = java.util.Arrays.stream(TenantUserController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permission);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
