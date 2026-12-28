package com.ld.dms.app.security.open;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.web.TraceIdFilter;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.integration.api.OpenCallbackContext;
import com.ld.dms.integration.api.OpenCallbackPrincipal;
import com.ld.dms.integration.application.channel.ChannelConfigService;
import com.ld.dms.integration.application.open.OpenNonceReplayGuard;
import com.ld.dms.integration.application.open.OpenSignatureVerifier;
import com.ld.dms.integration.domain.ChannelConfigEntity;
import com.ld.dms.tenant.api.TenantQueryFacade;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenCallbackAuthFilterTest {

    private static final long TENANT_ID = 42L;
    private static final long CHANNEL_ID = 7L;
    private static final String CHANNEL_CODE = "MALL_A";
    private static final String APP_KEY = "ak_test";
    private static final String SECRET = "super-secret-key";
    private static final String PATH = "/api/open/v1/orders/paid";
    private static final String EVENT_ID = "evt-001";
    private static final String NONCE = "nonce-001";
    private static final Instant NOW = Instant.parse("2026-12-28T08:00:00Z");
    private static final long NOW_EPOCH = NOW.getEpochSecond();
    private static final String TRACE_ID = "trace-open-1";
    private static final String BODY = "{\"orderNo\":\"A1\"}";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final PiiCryptoService piiCryptoService = new PiiCryptoService("test-master-key", "test-hmac-salt");
    private final OpenSignatureVerifier signatureVerifier = new OpenSignatureVerifier(Clock.fixed(NOW, ZoneOffset.UTC));
    private ChannelConfigService channelConfigService;
    private OpenNonceReplayGuard nonceReplayGuard;
    private TenantQueryFacade tenantQueryFacade;
    private OpenCallbackAuthFilter filter;
    private ListAppender<ILoggingEvent> auditAppender;
    private ChannelConfigEntity channel;

    @BeforeEach
    void setUp() {
        channelConfigService = mock(ChannelConfigService.class);
        nonceReplayGuard = mock(OpenNonceReplayGuard.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        filter = new OpenCallbackAuthFilter(
                channelConfigService, piiCryptoService, signatureVerifier, nonceReplayGuard, tenantQueryFacade, objectMapper);

        channel = new ChannelConfigEntity();
        channel.setId(CHANNEL_ID);
        channel.setTenantId(TENANT_ID);
        channel.setChannelType("MALL_WEBHOOK");
        channel.setChannelCode(CHANNEL_CODE);
        channel.setAppKey(APP_KEY);
        channel.setSecretEncrypted(piiCryptoService.encrypt(SECRET));
        channel.setStatus("ACTIVE");
        when(channelConfigService.findActiveMallWebhookByAppKey(APP_KEY)).thenReturn(Optional.of(channel));
        when(tenantQueryFacade.isTenantActive(TENANT_ID)).thenReturn(true);

        auditAppender = new ListAppender<>();
        auditAppender.start();
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).addAppender(auditAppender);
        MDC.put(TraceConstants.MDC_TRACE_ID, TRACE_ID);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).detachAppender(auditAppender);
        MDC.remove(TraceConstants.MDC_TRACE_ID);
        TenantContext.clear();
        OpenCallbackContext.clear();
    }

    @Test
    void validSignedRequestBindsContextsForDownstreamAndClearsThemAfter() throws Exception {
        MockHttpServletRequest request = signedRequest(BODY);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Long> tenantInside = new AtomicReference<>();
        AtomicReference<OpenCallbackPrincipal> principalInside = new AtomicReference<>();
        FilterChain chain = (req, res) -> {
            tenantInside.set(TenantContext.getTenantId());
            principalInside.set(OpenCallbackContext.require());
        };

        filter.doFilter(request, response, chain);

        assertThat(tenantInside.get()).isEqualTo(TENANT_ID);
        OpenCallbackPrincipal principal = principalInside.get();
        assertThat(principal.tenantId()).isEqualTo(TENANT_ID);
        assertThat(principal.channelId()).isEqualTo(CHANNEL_ID);
        assertThat(principal.channelCode()).isEqualTo(CHANNEL_CODE);
        assertThat(principal.appKey()).isEqualTo(APP_KEY);
        assertThat(principal.eventId()).isEqualTo(EVENT_ID);
        assertThat(principal.nonce()).isEqualTo(NONCE);
        assertThat(principal.timestampEpochSec()).isEqualTo(NOW_EPOCH);
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(OpenCallbackContext.get()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        verify(nonceReplayGuard).consumeOrReject(TENANT_ID, CHANNEL_CODE, NONCE);
        assertThat(auditAppender.list).isEmpty();
    }

    @Test
    void bodyOverOneMegabyteReturnsBadRequestWithoutContinuing() throws Exception {
        byte[] oversized = new byte[CachedBodyHttpServletRequest.MAX_BODY_BYTES + 1];
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.setContent(oversized);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Boolean> chainInvoked = new AtomicReference<>(false);

        filter.doFilter(request, response, (req, res) -> chainInvoked.set(true));

        assertThat(chainInvoked.get()).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        JsonNode body = assertErrorResponse(response, 40000);
        assertThat(body.get("message").asText()).contains("1MB");
        verify(channelConfigService, never()).findActiveMallWebhookByAppKey(anyString());
        verify(nonceReplayGuard, never()).consumeOrReject(anyLong(), anyString(), anyString());
    }

    @Test
    void missingRequiredHeaderReturnsUnauthorized() throws Exception {
        for (String missing : new String[]{
                OpenCallbackAuthFilter.HEADER_APP_KEY,
                OpenCallbackAuthFilter.HEADER_TIMESTAMP,
                OpenCallbackAuthFilter.HEADER_NONCE,
                OpenCallbackAuthFilter.HEADER_EVENT_ID,
                OpenCallbackAuthFilter.HEADER_SIGNATURE}) {
            MockHttpServletRequest request = signedRequest(BODY);
            request.removeHeader(missing);
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicReference<Boolean> chainInvoked = new AtomicReference<>(false);

            filter.doFilter(request, response, (req, res) -> chainInvoked.set(true));

            assertThat(chainInvoked.get()).as(missing).isFalse();
            assertThat(response.getStatus()).as(missing).isEqualTo(401);
            assertErrorResponse(response, 40100);
        }
        verify(channelConfigService, never()).findActiveMallWebhookByAppKey(anyString());
        verify(nonceReplayGuard, never()).consumeOrReject(anyLong(), anyString(), anyString());
        assertThat(auditAppender.list).hasSize(5);
    }

    @Test
    void timestampOutOfWindowOrNonNumericReturnsUnauthorized() throws Exception {
        MockHttpServletRequest expired = signedRequest(BODY);
        expired.removeHeader(OpenCallbackAuthFilter.HEADER_TIMESTAMP);
        expired.addHeader(OpenCallbackAuthFilter.HEADER_TIMESTAMP, String.valueOf(NOW_EPOCH - 301));
        MockHttpServletResponse expiredResponse = new MockHttpServletResponse();

        filter.doFilter(expired, expiredResponse, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(expiredResponse.getStatus()).isEqualTo(401);
        assertErrorResponse(expiredResponse, 40100);

        MockHttpServletRequest malformed = signedRequest(BODY);
        malformed.removeHeader(OpenCallbackAuthFilter.HEADER_TIMESTAMP);
        malformed.addHeader(OpenCallbackAuthFilter.HEADER_TIMESTAMP, "not-a-number");
        MockHttpServletResponse malformedResponse = new MockHttpServletResponse();

        filter.doFilter(malformed, malformedResponse, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(malformedResponse.getStatus()).isEqualTo(401);
        assertErrorResponse(malformedResponse, 40100);
        verify(channelConfigService, never()).findActiveMallWebhookByAppKey(anyString());
        assertThat(auditAppender.list)
                .extracting(ILoggingEvent::getFormattedMessage)
                .anyMatch(msg -> msg.contains("TIMESTAMP_OUT_OF_WINDOW"))
                .anyMatch(msg -> msg.contains("INVALID_TIMESTAMP"));
    }

    @Test
    void unknownAppKeyReturnsUnauthorizedWithoutDecryptingSecret() throws Exception {
        when(channelConfigService.findActiveMallWebhookByAppKey(APP_KEY)).thenReturn(Optional.empty());
        PiiCryptoService spyCrypto = mock(PiiCryptoService.class);
        OpenCallbackAuthFilter spyFilter = new OpenCallbackAuthFilter(
                channelConfigService, spyCrypto, signatureVerifier, nonceReplayGuard, tenantQueryFacade, objectMapper);
        MockHttpServletRequest request = signedRequest(BODY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        spyFilter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(response.getStatus()).isEqualTo(401);
        assertErrorResponse(response, 40100);
        verify(spyCrypto, never()).decrypt(anyString());
        verify(nonceReplayGuard, never()).consumeOrReject(anyLong(), anyString(), anyString());
        assertThat(auditAppender.list.get(0).getFormattedMessage()).contains("CHANNEL_NOT_FOUND");
    }

    @Test
    void tamperedSignatureReturnsUnauthorizedAndSkipsNonceGuard() throws Exception {
        MockHttpServletRequest request = signedRequest(BODY);
        request.setContent("{\"orderNo\":\"TAMPERED\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(response.getStatus()).isEqualTo(401);
        assertErrorResponse(response, 40100);
        verify(nonceReplayGuard, never()).consumeOrReject(anyLong(), anyString(), anyString());
        verify(tenantQueryFacade, never()).isTenantActive(anyLong());
        assertThat(auditAppender.list.get(0).getFormattedMessage()).contains("SIGNATURE_MISMATCH");
    }

    @Test
    void corruptedCiphertextReturnsUnauthorizedWithoutLeakingExceptionDetail() throws Exception {
        channel.setSecretEncrypted("v1:!!!not-base64!!!");
        MockHttpServletRequest request = signedRequest(BODY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(response.getStatus()).isEqualTo(401);
        JsonNode body = assertErrorResponse(response, 40100);
        assertThat(response.getContentAsString())
                .doesNotContain("v1:")
                .doesNotContain("Base64")
                .doesNotContain("IllegalArgument");
        assertThat(body.get("message").asText()).isEqualTo("开放回调鉴权失败");
        verify(nonceReplayGuard, never()).consumeOrReject(anyLong(), anyString(), anyString());
        assertThat(auditAppender.list.get(0).getFormattedMessage()).contains("CHANNEL_SECRET_UNREADABLE");
    }

    @Test
    void corruptedCiphertextWithWrongKeyReturnsUnauthorized() throws Exception {
        PiiCryptoService otherKeyCrypto = new PiiCryptoService("another-master-key", "another-salt");
        channel.setSecretEncrypted(otherKeyCrypto.encrypt(SECRET));
        MockHttpServletRequest request = signedRequest(BODY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(response.getStatus()).isEqualTo(401);
        assertErrorResponse(response, 40100);
        assertThat(response.getContentAsString()).doesNotContain("PII").doesNotContain("解密");
    }

    @Test
    void replayedNonceReturnsUnauthorized() throws Exception {
        doThrow(new BusinessException(ErrorCode.UNAUTHORIZED, "请求 Nonce 已使用"))
                .when(nonceReplayGuard).consumeOrReject(TENANT_ID, CHANNEL_CODE, NONCE);
        MockHttpServletRequest request = signedRequest(BODY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(response.getStatus()).isEqualTo(401);
        assertErrorResponse(response, 40100);
        verify(tenantQueryFacade, never()).isTenantActive(anyLong());
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(OpenCallbackContext.get()).isNull();
        assertThat(auditAppender.list.get(0).getFormattedMessage()).contains("NONCE_REPLAYED");
    }

    @Test
    void redisFailureFailsClosedWithInternalError() throws Exception {
        doThrow(new BusinessException(ErrorCode.INTERNAL_ERROR, "防重放校验服务暂不可用"))
                .when(nonceReplayGuard).consumeOrReject(TENANT_ID, CHANNEL_CODE, NONCE);
        MockHttpServletRequest request = signedRequest(BODY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain must not run");
        });

        assertThat(response.getStatus()).isEqualTo(500);
        assertErrorResponse(response, 50000);
        verify(tenantQueryFacade, never()).isTenantActive(anyLong());
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void suspendedTenantReturnsForbiddenTenantSuspended() throws Exception {
        when(tenantQueryFacade.isTenantActive(TENANT_ID)).thenReturn(false);
        MockHttpServletRequest request = signedRequest(BODY);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Boolean> chainInvoked = new AtomicReference<>(false);

        filter.doFilter(request, response, (req, res) -> chainInvoked.set(true));

        assertThat(chainInvoked.get()).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode body = assertErrorResponse(response, 40302);
        assertThat(body.get("message").asText()).isEqualTo("租户已停用");
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(OpenCallbackContext.get()).isNull();
    }

    @Test
    void optionsPreflightAndNonOpenPathsAreSkipped() throws Exception {
        MockHttpServletRequest options = new MockHttpServletRequest("OPTIONS", PATH);
        AtomicReference<Boolean> optionsInvoked = new AtomicReference<>(false);
        filter.doFilter(options, new MockHttpServletResponse(), (req, res) -> optionsInvoked.set(true));
        assertThat(optionsInvoked.get()).isTrue();

        MockHttpServletRequest other = new MockHttpServletRequest("POST", "/api/tenant/v1/integration/channels");
        AtomicReference<Boolean> otherInvoked = new AtomicReference<>(false);
        filter.doFilter(other, new MockHttpServletResponse(), (req, res) -> otherInvoked.set(true));
        assertThat(otherInvoked.get()).isTrue();
        verify(channelConfigService, never()).findActiveMallWebhookByAppKey(anyString());
    }

    @Test
    void errorResponseCarriesTraceIdFromMdcAfterTraceIdFilter() throws Exception {
        MockHttpServletRequest request = signedRequest(BODY);
        request.removeHeader(OpenCallbackAuthFilter.HEADER_SIGNATURE);
        request.removeHeader(TraceConstants.TRACE_ID_HEADER);
        request.addHeader(TraceConstants.TRACE_ID_HEADER, "trace-from-filter");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new TraceIdFilter().doFilter(request, response, (req, res) -> filter.doFilter(req, res, (r2, s2) -> {
            throw new AssertionError("chain must not run");
        }));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.get("code").asInt()).isEqualTo(40100);
        assertThat(body.get("traceId").asText()).isEqualTo("trace-from-filter");
    }

    @Test
    void filterRegistrationTargetsOpenPathsAndRunsAfterTraceIdFilter() {
        OpenWebFilterConfig config = new OpenWebFilterConfig();

        FilterRegistrationBean<TraceIdFilter> traceRegistration =
                config.traceIdFilterRegistration(new TraceIdFilter());
        FilterRegistrationBean<OpenCallbackAuthFilter> openRegistration = config.openCallbackAuthFilterRegistration(
                channelConfigService, piiCryptoService, signatureVerifier, nonceReplayGuard, tenantQueryFacade, objectMapper);

        assertThat(openRegistration.getUrlPatterns()).containsExactly("/api/open/*");
        assertThat(traceRegistration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
        assertThat(openRegistration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 10);
        assertThat(openRegistration.getOrder()).isGreaterThan(traceRegistration.getOrder());
    }

    private MockHttpServletRequest signedRequest(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        String timestamp = String.valueOf(NOW_EPOCH);
        String signature = signatureVerifier.computeSignature(SECRET, "POST", PATH, timestamp, NONCE,
                body.getBytes(StandardCharsets.UTF_8));
        request.addHeader(OpenCallbackAuthFilter.HEADER_APP_KEY, APP_KEY);
        request.addHeader(OpenCallbackAuthFilter.HEADER_TIMESTAMP, timestamp);
        request.addHeader(OpenCallbackAuthFilter.HEADER_NONCE, NONCE);
        request.addHeader(OpenCallbackAuthFilter.HEADER_EVENT_ID, EVENT_ID);
        request.addHeader(OpenCallbackAuthFilter.HEADER_SIGNATURE, signature);
        return request;
    }

    private JsonNode assertErrorResponse(MockHttpServletResponse response, int expectedCode) throws Exception {
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = objectMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.get("code").asInt()).isEqualTo(expectedCode);
        assertThat(body.get("traceId").asText()).isEqualTo(TRACE_ID);
        return body;
    }
}
