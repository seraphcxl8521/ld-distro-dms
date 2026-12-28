package com.ld.dms.app.export;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import jakarta.servlet.ServletOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CsvExportExecutorTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0);

    private Set<String> redisKeys;
    private ExportRateLimiter rateLimiter;
    private ExportProperties properties;
    private CsvExportExecutor executor;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisKeys = new HashSet<>();
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenAnswer(invocation -> {
                    String key = invocation.getArgument(0);
                    Duration ttl = invocation.getArgument(2);
                    if (!redisKeys.add(key)) {
                        return false;
                    }
                    return true;
                });
        when(redisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenReturn(9L);
        properties = new ExportProperties();
        rateLimiter = new ExportRateLimiter(redisTemplate, properties);
        executor = new CsvExportExecutor(rateLimiter, properties);
        auditAppender = new ListAppender<>();
        auditAppender.start();
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).addAppender(auditAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).detachAppender(auditAppender);
    }

    private static ExportRequestContext ctx(LocalDateTime from, LocalDateTime to) {
        return new ExportRequestContext(1001L, ExportChannel.TENANT, 88L,
                "ORDER", "tenant-orders-202612", "status=PAID", from, to);
    }

    private static List<CsvCell> row(String orderNo) {
        return List.of(CsvCell.text(orderNo), CsvCell.number("123.45"));
    }

    @Test
    void missingTimeWindowOrOver93DaysThrows400WithoutTouchingRateLimit() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean counted = new AtomicBoolean(false);

        assertThatThrownBy(() -> executor.export(ctx(FROM, null), () -> {
            counted.set(true);
            return 1L;
        }, (page, size) -> List.of(), List.of("订单号"), item -> row("X"), response))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        assertThatThrownBy(() -> executor.export(ctx(FROM, FROM.plusDays(93).plusNanos(1)), () -> {
            counted.set(true);
            return 1L;
        }, (page, size) -> List.of(), List.of("订单号"), item -> row("X"), response))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));

        assertThat(counted).isFalse();
        assertThat(redisKeys).isEmpty();
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(auditAppender.list).isEmpty();
    }

    @Test
    void rowCountOverLimitThrows422WithoutTouchingResponseStreamAndAuditsRejectedLimit() {
        MockHttpServletResponse response = new MockHttpServletResponse() {
            @Override
            public ServletOutputStream getOutputStream() {
                throw new AssertionError("预检失败不得触碰响应输出流");
            }
        };

        assertThatThrownBy(() -> executor.export(ctx(FROM, TO), () -> 10_001L,
                (page, size) -> List.of(), List.of("订单号"), item -> row("X"), response))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getErrorCode()).isEqualTo(ErrorCode.EXPORT_ROW_LIMIT_EXCEEDED);
                    assertThat(business.getErrorCode().httpStatus()).isEqualTo(422);
                });

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isNull();
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"outcome\":\"REJECTED_LIMIT\"")
                .contains("\"rowCount\":0");
    }

    @Test
    void configuredMaxRowsOverridesChannelDefaults() {
        properties.getMaxRows().setTenant(5);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> executor.export(ctx(FROM, TO), () -> 6L,
                (page, size) -> List.of(), List.of("订单号"), item -> row("X"), response))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.EXPORT_ROW_LIMIT_EXCEEDED));
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void distributorLimitIs2000AndTenantLimitIs10000() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        ExportRequestContext distributorCtx = new ExportRequestContext(1001L, ExportChannel.DISTRIBUTOR, 66L,
                "ORDER", "distributor-orders", "", FROM, TO);

        assertThatThrownBy(() -> executor.export(distributorCtx, () -> 2_001L,
                (page, size) -> List.of(), List.of("订单号"), item -> row("X"), response))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.EXPORT_ROW_LIMIT_EXCEEDED));
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void rateLimitedExportThrows429AndAuditsRateLimited() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        rateLimiter.acquire(ExportChannel.TENANT, 1001L, 88L);

        assertThatThrownBy(() -> executor.export(ctx(FROM, TO), () -> 1L,
                (page, size) -> List.of(), List.of("订单号"), item -> row("X"), response))
                .isInstanceOf(ExportRateLimitException.class)
                .satisfies(ex -> assertThat(((ExportRateLimitException) ex).getRetryAfterSeconds()).isEqualTo(9L));

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"outcome\":\"RATE_LIMITED\"")
                .contains("\"rowCount\":0");
    }

    @Test
    void successfulExportStreamsUtf8BomHeaderAndAllRowsInBatchesWithSuccessAudit() throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        List<Integer> requestedPages = new ArrayList<>();
        List<Integer> requestedSizes = new ArrayList<>();
        List<String> rows = new ArrayList<>();
        for (int i = 1; i <= 1_500; i++) {
            rows.add("ORD" + i);
        }

        executor.export(ctx(FROM, TO), rows::size, (pageNo, pageSize) -> {
            requestedPages.add(pageNo);
            requestedSizes.add(pageSize);
            int fromIndex = (pageNo - 1) * pageSize;
            if (fromIndex >= rows.size()) {
                return List.of();
            }
            return rows.subList(fromIndex, Math.min(fromIndex + pageSize, rows.size()));
        }, List.of("订单号", "金额（元）"), CsvExportExecutorTest::row, response);

        byte[] bytes = response.getContentAsByteArray();
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);
        String body = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertThat(body).startsWith("订单号,金额（元）\r\nORD1,123.45\r\n");
        assertThat(body).endsWith("ORD1500,123.45\r\n");
        assertThat(body.split("\r\n")).hasSize(1_500 + 1);
        assertThat(requestedPages).containsExactly(1, 2, 3);
        assertThat(requestedSizes).containsOnly(CsvExportExecutor.BATCH_SIZE);

        assertThat(response.getContentType()).isEqualTo("text/csv; charset=UTF-8");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"tenant-orders-202612.csv\"");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");

        assertThat(auditAppender.list).hasSize(1);
        String audit = auditAppender.list.get(0).getFormattedMessage();
        assertThat(audit)
                .contains("\"tenantId\":1001")
                .contains("\"channel\":\"TENANT\"")
                .contains("\"operatorId\":88")
                .contains("\"documentType\":\"ORDER\"")
                .contains("\"filterSummary\":\"status=PAID\"")
                .contains("\"rowCount\":1500")
                .contains("\"outcome\":\"SUCCESS\"");
    }

    @Test
    void failureDuringStreamingAuditsError() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> executor.export(ctx(FROM, TO), () -> 1L,
                (page, size) -> List.of("ORD1"), List.of("订单号"),
                item -> {
                    throw new IllegalStateException("boom");
                }, response))
                .isInstanceOf(IllegalStateException.class);

        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"outcome\":\"ERROR\"")
                .contains("\"rowCount\":0");
    }

    @Test
    void fileNamePrefixIsSanitized() {
        assertThat(CsvExportExecutor.sanitizeFileName("orders 2026/12;\"x\"")).isEqualTo("orders_2026_12__x_");
        assertThat(CsvExportExecutor.sanitizeFileName("  ")).isEqualTo("export");
    }
}
