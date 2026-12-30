package com.ld.dms.app.audit;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.app.infrastructure.audit.AuditLogEntity;
import com.ld.dms.app.infrastructure.mapper.AuditLogMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditLogQueryServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long OPERATOR_ID = 10002L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 30, 10, 0);
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0);

    private AuditLogMapper auditLogMapper;
    private AuditLogQueryService service;

    @BeforeEach
    void setUp() {
        auditLogMapper = mock(AuditLogMapper.class);
        service = new AuditLogQueryService(auditLogMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageTenantLogsAppliesTenantScopeFiltersAndSort() {
        AuditLogEntity entity = new AuditLogEntity();
        entity.setId(1001L);
        entity.setTenantId(TENANT_ID);
        entity.setChannel("tenant");
        entity.setOperatorId(OPERATOR_ID);
        entity.setAction("TENANT_LOGIN");
        entity.setTargetType("USER");
        entity.setTargetId("10002");
        entity.setResult("SUCCESS");
        entity.setClientIp("10.0.0.1");
        entity.setDetail("tenantCode=DEMO_TENANT");
        entity.setTraceId("trace-1");
        entity.setCreatedAt(NOW);
        when(auditLogMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<AuditLogEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(entity));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<AuditLogItemView> page = service.pageTenantLogs(TENANT_ID,
                new AuditLogQuery(OPERATOR_ID, "tenant", "LOGIN", "SUCCESS", FROM, TO,
                        "createdAt", "DESC", 2, 10));

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        assertThat(page.items()).hasSize(1);
        AuditLogItemView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(1001L);
        assertThat(view.channel()).isEqualTo("tenant");
        assertThat(view.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(view.action()).isEqualTo("TENANT_LOGIN");
        assertThat(view.targetType()).isEqualTo("USER");
        assertThat(view.targetId()).isEqualTo("10002");
        assertThat(view.result()).isEqualTo("SUCCESS");
        assertThat(view.clientIp()).isEqualTo("10.0.0.1");
        assertThat(view.detail()).isEqualTo("tenantCode=DEMO_TENANT");
        assertThat(view.traceId()).isEqualTo("trace-1");
        assertThat(view.createdAt()).isEqualTo(NOW);

        ArgumentCaptor<Page<AuditLogEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<AuditLogEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(auditLogMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(10);
        assertThat(pageCaptor.getValue().searchCount()).isTrue();
        QueryWrapper<AuditLogEntity> wrapper = (QueryWrapper<AuditLogEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("operator_id").contains("channel")
                .contains("action LIKE").contains("result")
                .contains("created_at >=").contains("created_at <")
                .contains("ORDER BY created_at DESC,id DESC")
                .doesNotContain("LIMIT");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, OPERATOR_ID, "tenant", "%LOGIN%", "SUCCESS", FROM, TO);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageTenantLogsSkipsCountWhenSearchCountFalse() {
        when(auditLogMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<AuditLogEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        PageResult<AuditLogItemView> page = service.pageTenantLogs(TENANT_ID,
                new AuditLogQuery(null, null, null, null, null, null, null, null, 1, 20), false);

        assertThat(page.items()).isEmpty();
        ArgumentCaptor<Page<AuditLogEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        verify(auditLogMapper).selectPage(pageCaptor.capture(), any(Wrapper.class));
        assertThat(pageCaptor.getValue().searchCount()).isFalse();
    }

    @Test
    void rejectsInvalidPaginationRangeAndSort() {
        assertThatThrownBy(() -> service.pageTenantLogs(TENANT_ID,
                new AuditLogQuery(null, null, null, null, null, null, null, null, 1, 101)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.pageTenantLogs(TENANT_ID,
                new AuditLogQuery(null, null, null, null, TO, FROM, null, null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.pageTenantLogs(TENANT_ID,
                new AuditLogQuery(null, null, null, null, null, null, "operatorId", "DESC", 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }
}
