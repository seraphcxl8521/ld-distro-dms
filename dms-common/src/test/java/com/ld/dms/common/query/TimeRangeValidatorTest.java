package com.ld.dms.common.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TimeRangeValidatorTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);

    @Test
    void allowsMissingOrOneSidedRangeForListQueries() {
        TimeRangeValidator.validateOptionalRange(null, null);
        TimeRangeValidator.validateOptionalRange(FROM, null);
        TimeRangeValidator.validateOptionalRange(null, FROM);
        TimeRangeValidator.validateOptionalRange(FROM, FROM.plusSeconds(1));
    }

    @Test
    void rejectsNonIncreasingRangeForListQueries() {
        for (LocalDateTime[] range : new LocalDateTime[][]{
                {FROM, FROM}, {FROM, FROM.minusSeconds(1)}}) {
            assertThatThrownBy(() -> TimeRangeValidator.validateOptionalRange(range[0], range[1]))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.BAD_REQUEST);
        }
    }

    @Test
    void acceptsExactlyMaxDaysWindow() {
        ExportTimeWindow window = TimeRangeValidator.validateExportWindow(FROM, FROM.plusDays(93));
        assertThat(window.from()).isEqualTo(FROM);
        assertThat(window.to()).isEqualTo(FROM.plusDays(93));
        assertThat(ExportTimeWindow.of(FROM, FROM.plusDays(93))).isEqualTo(window);
        assertThat(ExportTimeWindow.of(FROM, FROM.plusDays(30), 30)).isEqualTo(
                new ExportTimeWindow(FROM, FROM.plusDays(30)));
    }

    @Test
    void rejectsWindowLongerThanMaxDaysByOneSecond() {
        assertThatThrownBy(() -> TimeRangeValidator.validateExportWindow(FROM, FROM.plusDays(93).plusSeconds(1)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void rejectsMissingOrNonIncreasingExportWindow() {
        for (LocalDateTime[] range : new LocalDateTime[][]{
                {null, null}, {FROM, null}, {null, FROM}, {FROM, FROM}, {FROM, FROM.minusSeconds(1)}}) {
            assertThatThrownBy(() -> TimeRangeValidator.validateExportWindow(range[0], range[1]))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.BAD_REQUEST);
        }
    }

    @Test
    void recordRejectsInvalidBoundsDirectly() {
        assertThatThrownBy(() -> new ExportTimeWindow(FROM, FROM))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void defaultsTo93Days() {
        assertThat(ExportTimeWindow.DEFAULT_MAX_DAYS).isEqualTo(93);
    }
}
