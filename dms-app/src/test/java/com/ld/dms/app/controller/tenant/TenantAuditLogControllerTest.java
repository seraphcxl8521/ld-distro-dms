package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.app.audit.AuditLogItemView;
import com.ld.dms.app.audit.AuditLogQuery;
import com.ld.dms.app.audit.AuditLogQueryService;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantAuditLogControllerTest {

    private static final long TENANT_ID = 10L;
    private static final long OPERATOR_ID = 10002L;

    private AuditLogQueryService auditLogQueryService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        auditLogQueryService = mock(AuditLogQueryService.class);
        mockMvc = TenantControllerTestSupport.mockMvc(new TenantAuditLogController(auditLogQueryService));
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
        TenantContext.clear();
    }

    @Test
    void listAuditLogsMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        AuditLogItemView view = new AuditLogItemView(9001L, "tenant", OPERATOR_ID, "TENANT_LOGIN",
                "USER", "10002", "SUCCESS", "10.0.0.1", "tenantCode=DEMO_TENANT", "trace-1", now);
        AuditLogQuery expected = new AuditLogQuery(OPERATOR_ID, "tenant", "LOGIN", "SUCCESS",
                from, to, "createdAt", "DESC", 2, 10);
        when(auditLogQueryService.pageTenantLogs(TENANT_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        TenantContext.setTenantId(TENANT_ID);
        TenantControllerTestSupport.withLogin(OPERATOR_ID, () -> mockMvc.perform(
                        get("/api/tenant/v1/audit-logs")
                                .param("operatorId", "10002")
                                .param("channel", "tenant")
                                .param("action", "LOGIN")
                                .param("result", "SUCCESS")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "createdAt")
                                .param("sortDir", "DESC")
                                .param("pageNo", "2")
                                .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(TenantControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].action").value("TENANT_LOGIN"))
                .andExpect(jsonPath("$.data.items[0].result").value("SUCCESS")));
        verify(auditLogQueryService).pageTenantLogs(TENANT_ID, expected);
    }

    @Test
    void listAuditLogsSkipsTotalWhenWithTotalFalse() throws Exception {
        AuditLogQuery expected = new AuditLogQuery(null, null, null, null, null, null,
                null, null, 1, 20);
        when(auditLogQueryService.pageTenantLogs(TENANT_ID, expected, false))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        TenantContext.setTenantId(TENANT_ID);
        TenantControllerTestSupport.withLogin(OPERATOR_ID, () -> mockMvc.perform(
                        get("/api/tenant/v1/audit-logs").param("withTotal", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(0)));
        verify(auditLogQueryService).pageTenantLogs(TENANT_ID, expected, false);
    }

    @Test
    void securedMethodRequiresAuditReadPermission() throws Exception {
        Method method = TenantAuditLogController.class.getDeclaredMethod("listAuditLogs",
                Long.class, String.class, String.class, String.class,
                LocalDateTime.class, LocalDateTime.class, String.class, String.class,
                Integer.class, Integer.class, Boolean.class);
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).isNotNull();
        assertThat(annotation.value()).containsExactly("audit:read");
    }
}
