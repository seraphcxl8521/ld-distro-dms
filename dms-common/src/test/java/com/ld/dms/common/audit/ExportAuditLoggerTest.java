package com.ld.dms.common.audit;

import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExportAuditLoggerTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void formatContainsRequiredFieldsAndFallsBackToTenantContext() {
        TenantContext.setTenantId(7L);
        ExportAuditEvent event = new ExportAuditEvent(
                "trace-9", null, ExportChannel.TENANT, 88L, "ORDER",
                "status=PAID,timeField=paidAt", 1200L, 345L, ExportOutcome.SUCCESS);

        String line = ExportAuditLogger.format(event);

        assertThat(line)
                .startsWith("{")
                .endsWith("}")
                .contains("\"traceId\":\"trace-9\"")
                .contains("\"tenantId\":7")
                .contains("\"channel\":\"TENANT\"")
                .contains("\"operatorId\":88")
                .contains("\"documentType\":\"ORDER\"")
                .contains("\"filterSummary\":\"status=PAID,timeField=paidAt\"")
                .contains("\"rowCount\":1200")
                .contains("\"durationMs\":345")
                .contains("\"outcome\":\"SUCCESS\"");
    }

    @Test
    void escapesFilterSummaryAndWritesSingleLine() {
        ExportAuditEvent event = new ExportAuditEvent(
                "t-2", 0L, ExportChannel.DISTRIBUTOR, null, "COMMISSION_RECORD",
                "note=\"x\"\nnext", 0L, 1L, ExportOutcome.REJECTED_LIMIT);

        String line = ExportAuditLogger.format(event);

        assertThat(line).doesNotContain("\n");
        assertThat(line).contains("\"filterSummary\":\"note=\\\"x\\\"\\nnext\"");
        assertThat(line).contains("\"tenantId\":0").contains("\"operatorId\":null");
        assertThat(line).contains("\"outcome\":\"REJECTED_LIMIT\"");
    }

    @Test
    void rejectsNullEventAndLogsWithoutThrowing() {
        assertThatThrownBy(() -> ExportAuditLogger.log(null))
                .isInstanceOf(IllegalArgumentException.class);
        ExportAuditLogger.log(new ExportAuditEvent(
                null, 1L, ExportChannel.TENANT, 2L, "LEDGER", "", 10L, 20L, ExportOutcome.RATE_LIMITED));
    }
}
