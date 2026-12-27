package com.ld.dms.app.controller.platform;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.tenant.application.platform.CreatePlatformAdminCommand;
import com.ld.dms.tenant.application.platform.PlatformAdminService;
import com.ld.dms.tenant.application.platform.PlatformAdminView;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlatformAdminControllerTest {

    private PlatformAdminService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(PlatformAdminService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new PlatformAdminController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        MDC.put("traceId", "trace-a1");
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
        IamStpKit.PLATFORM.login(10L);
    }

    @AfterEach
    void tearDown() {
        IamStpKit.PLATFORM.logout();
        MDC.remove("traceId");
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void listAppliesPagingDefaultsAndFilters() throws Exception {
        when(service.listAdmins(new PageQuery(2, 50), "root", UserStatus.ACTIVE))
                .thenReturn(new PageResult<>(List.of(view(1L, "root")), 1L, 2, 50));

        mockMvc.perform(get("/api/platform/v1/admins")
                        .param("pageNo", "2")
                        .param("pageSize", "50")
                        .param("keyword", "root")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.pageSize").value(50))
                .andExpect(jsonPath("$.data.items[0].username").value("root"))
                .andExpect(jsonPath("$.traceId").value("trace-a1"));

        verify(service).listAdmins(new PageQuery(2, 50), "root", UserStatus.ACTIVE);
    }

    @Test
    void listUsesDefaultsWhenPagingParamsAbsent() throws Exception {
        when(service.listAdmins(PageQuery.of(null, null), null, null))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        mockMvc.perform(get("/api/platform/v1/admins"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageNo").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(20));

        verify(service).listAdmins(new PageQuery(1, 20), null, null);
    }

    @Test
    void createMapsRequestToCommandWithOperatorAndClientIp() throws Exception {
        when(service.createAdmin(any(), eq(10L), eq("127.0.0.1"))).thenReturn(view(11L, "ops"));

        mockMvc.perform(post("/api/platform/v1/admins")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ops\",\"password\":\"secret123\",\"mobile\":\"13800001234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(11))
                .andExpect(jsonPath("$.traceId").value("trace-a1"));

        ArgumentCaptor<CreatePlatformAdminCommand> captor = ArgumentCaptor.forClass(CreatePlatformAdminCommand.class);
        verify(service).createAdmin(captor.capture(), eq(10L), eq("127.0.0.1"));
        assertThat(captor.getValue()).isEqualTo(
                new CreatePlatformAdminCommand("ops", "secret123", "13800001234"));
    }

    @Test
    void createRejectsInvalidBody() throws Exception {
        mockMvc.perform(post("/api/platform/v1/admins")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ops\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(post("/api/platform/v1/admins")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ops\",\"password\":\"secret123\",\"mobile\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        verifyNoInteractions(service);
    }

    @Test
    void updateStatusDelegatesWithPathIdAndOperator() throws Exception {
        when(service.updateStatus(11L, UserStatus.DISABLED, 10L, "127.0.0.1"))
                .thenReturn(new PlatformAdminView(11L, "ops", null, UserStatus.DISABLED, LocalDateTime.of(2026, 1, 1, 0, 0)));

        mockMvc.perform(patch("/api/platform/v1/admins/11/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"))
                .andExpect(jsonPath("$.traceId").value("trace-a1"));

        verify(service).updateStatus(11L, UserStatus.DISABLED, 10L, "127.0.0.1");
    }

    @Test
    void updateStatusRequiresStatusField() throws Exception {
        mockMvc.perform(patch("/api/platform/v1/admins/11/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        verifyNoInteractions(service);
    }

    @Test
    void deleteDelegatesAndPropagatesBusinessErrors() throws Exception {
        mockMvc.perform(delete("/api/platform/v1/admins/11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value("trace-a1"));
        verify(service).softDelete(11L, 10L, "127.0.0.1");

        doThrow(new BusinessException(ErrorCode.SELF_OPERATION_FORBIDDEN))
                .when(service).softDelete(10L, 10L, "127.0.0.1");

        mockMvc.perform(delete("/api/platform/v1/admins/10"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42203))
                .andExpect(jsonPath("$.traceId").value("trace-a1"));
    }

    private static PlatformAdminView view(long id, String username) {
        return new PlatformAdminView(id, username, null, UserStatus.ACTIVE, LocalDateTime.of(2026, 1, 1, 0, 0));
    }
}
