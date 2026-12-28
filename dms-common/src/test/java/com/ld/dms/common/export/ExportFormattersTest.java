package com.ld.dms.common.export;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ExportFormattersTest {

    @Test
    void formatsYuanWithTwoDecimals() {
        assertThat(ExportFormatters.formatYuan(12345L)).isEqualTo("123.45");
        assertThat(ExportFormatters.formatYuan(-500L)).isEqualTo("-5.00");
        assertThat(ExportFormatters.formatYuan(0L)).isEqualTo("0.00");
        assertThat(ExportFormatters.formatYuan(5L)).isEqualTo("0.05");
        assertThat(ExportFormatters.formatYuan(null)).isEmpty();
    }

    @Test
    void formatsPercentFromBasisPoints() {
        assertThat(ExportFormatters.formatPercent(1250)).isEqualTo("12.50%");
        assertThat(ExportFormatters.formatPercent(0)).isEqualTo("0.00%");
        assertThat(ExportFormatters.formatPercent(-100)).isEqualTo("-1.00%");
        assertThat(ExportFormatters.formatPercent(null)).isEmpty();
    }

    @Test
    void formatsDateTime() {
        assertThat(ExportFormatters.formatDateTime(LocalDateTime.of(2026, 12, 28, 9, 5, 7)))
                .isEqualTo("2026-12-28 09:05:07");
        assertThat(ExportFormatters.formatDateTime(null)).isEmpty();
    }

    @Test
    void exportChannelDefaults() {
        assertThat(ExportChannel.TENANT.maxRows()).isEqualTo(10_000);
        assertThat(ExportChannel.TENANT.rateLimitWindowSeconds()).isEqualTo(10);
        assertThat(ExportChannel.DISTRIBUTOR.maxRows()).isEqualTo(2_000);
        assertThat(ExportChannel.DISTRIBUTOR.rateLimitWindowSeconds()).isEqualTo(60);
    }
}
