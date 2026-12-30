package com.ld.dms.app.infrastructure.audit;

import com.ld.dms.app.infrastructure.mapper.AuditLogMapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditLogSinkTest {

    private AuditLogMapper auditLogMapper;
    private AuditLogSink sink;

    @BeforeEach
    void setUp() {
        auditLogMapper = mock(AuditLogMapper.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        sink = new AuditLogSink(auditLogMapper, transactionManager);
    }

    @AfterEach
    void tearDown() {
        SecurityAuditLogger.clearSink();
        TenantContext.clear();
    }

    @Test
    void registersSinkAndPersistsResolvedEvent() {
        sink.register();
        TenantContext.setTenantId(12L);

        SecurityAuditLogger.log(new SecurityAuditEvent(
                "trace-1", "tenant", null, 99L, "TENANT_LOGIN", "USER", "99",
                "SUCCESS", "10.0.0.1", "tenantCode=DEMO_TENANT"));

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogMapper).insert(captor.capture());
        AuditLogEntity entity = captor.getValue();
        assertThat(entity.getTenantId()).isEqualTo(12L);
        assertThat(entity.getChannel()).isEqualTo("tenant");
        assertThat(entity.getOperatorId()).isEqualTo(99L);
        assertThat(entity.getAction()).isEqualTo("TENANT_LOGIN");
        assertThat(entity.getTargetType()).isEqualTo("USER");
        assertThat(entity.getTargetId()).isEqualTo("99");
        assertThat(entity.getResult()).isEqualTo("SUCCESS");
        assertThat(entity.getClientIp()).isEqualTo("10.0.0.1");
        assertThat(entity.getDetail()).isEqualTo("tenantCode=DEMO_TENANT");
        assertThat(entity.getTraceId()).isEqualTo("trace-1");
        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getUpdatedAt()).isNotNull();
    }

    @Test
    void defaultsBlankFieldsAndTruncatesToColumnWidths() {
        String longDetail = "x".repeat(1500);
        sink.accept(new SecurityAuditEvent(
                null, null, 0L, null, null, null, "t".repeat(200),
                null, "1.2.3.4", longDetail));

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogMapper).insert(captor.capture());
        AuditLogEntity entity = captor.getValue();
        assertThat(entity.getTenantId()).isZero();
        assertThat(entity.getChannel()).isEqualTo("unknown");
        assertThat(entity.getAction()).isEqualTo("UNKNOWN");
        assertThat(entity.getTargetType()).isEqualTo("UNKNOWN");
        assertThat(entity.getResult()).isEqualTo("UNKNOWN");
        assertThat(entity.getTargetId()).hasSize(128);
        assertThat(entity.getDetail()).hasSize(1024);
    }

    @Test
    void sinkFailureDoesNotBreakCaller() {
        sink.register();
        doThrow(new IllegalStateException("db down")).when(auditLogMapper).insert(any(AuditLogEntity.class));

        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, "tenant", 1L, 2L, "TENANT_LOGIN", "USER", "2",
                "SUCCESS", "127.0.0.1", "detail"));
    }
}
