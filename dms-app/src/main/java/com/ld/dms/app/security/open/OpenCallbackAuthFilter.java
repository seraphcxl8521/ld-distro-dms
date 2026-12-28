package com.ld.dms.app.security.open;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.response.ApiResponse;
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
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.server.RequestPath;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ServletRequestPathUtils;

import java.io.IOException;
import java.util.Optional;

/**
 * 开放回调鉴权过滤器：仅拦截 /api/open/**，按 011 §3.2 顺序执行
 * 请求体缓存(1MB) → 必填头与时间窗 → 渠道反查 → 解密验签 → Nonce 防重放 → 租户活跃校验 → 上下文绑定与清理。
 */
public class OpenCallbackAuthFilter extends OncePerRequestFilter {

    public static final String HEADER_APP_KEY = "X-App-Key";
    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    public static final String HEADER_NONCE = "X-Nonce";
    public static final String HEADER_EVENT_ID = "X-Event-Id";
    public static final String HEADER_SIGNATURE = "X-Signature";

    private static final String OPEN_PATH_PREFIX = "/api/open";
    private static final String CHANNEL_OPEN = "open";
    private static final String TARGET_TYPE = "OPEN_CALLBACK";
    private static final String ACTION_AUTH = "OPEN_CALLBACK_AUTH";
    private static final String RESULT_FAILED = "FAILED";
    private static final String CONTENT_TYPE_JSON_UTF8 = "application/json;charset=UTF-8";
    private static final int MAX_APP_KEY_LENGTH = 128;
    private static final int MAX_TIMESTAMP_LENGTH = 20;
    private static final int MAX_NONCE_LENGTH = 128;
    private static final int MAX_EVENT_ID_LENGTH = 128;
    private static final int MAX_SIGNATURE_LENGTH = 128;

    private final ChannelConfigService channelConfigService;
    private final PiiCryptoService piiCryptoService;
    private final OpenSignatureVerifier openSignatureVerifier;
    private final OpenNonceReplayGuard openNonceReplayGuard;
    private final TenantQueryFacade tenantQueryFacade;
    private final ObjectMapper objectMapper;

    public OpenCallbackAuthFilter(ChannelConfigService channelConfigService,
                                  PiiCryptoService piiCryptoService,
                                  OpenSignatureVerifier openSignatureVerifier,
                                  OpenNonceReplayGuard openNonceReplayGuard,
                                  TenantQueryFacade tenantQueryFacade,
                                  ObjectMapper objectMapper) {
        this.channelConfigService = channelConfigService;
        this.piiCryptoService = piiCryptoService;
        this.openSignatureVerifier = openSignatureVerifier;
        this.openNonceReplayGuard = openNonceReplayGuard;
        this.tenantQueryFacade = tenantQueryFacade;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = pathWithinApplication(request);
        return !(path.equals(OPEN_PATH_PREFIX) || path.startsWith(OPEN_PATH_PREFIX + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String traceId = MDC.get(TraceConstants.MDC_TRACE_ID);

        CachedBodyHttpServletRequest cachedRequest;
        try {
            cachedRequest = new CachedBodyHttpServletRequest(request);
        } catch (BusinessException e) {
            writeError(response, e.getErrorCode(), e.getMessage(), traceId);
            return;
        }

        String appKey = request.getHeader(HEADER_APP_KEY);
        String timestamp = request.getHeader(HEADER_TIMESTAMP);
        String nonce = request.getHeader(HEADER_NONCE);
        String eventId = request.getHeader(HEADER_EVENT_ID);
        String signature = request.getHeader(HEADER_SIGNATURE);

        String headerError = validateHeaders(appKey, timestamp, nonce, eventId, signature);
        if (headerError != null) {
            auditFailed(appKey, "reason=" + headerError);
            writeError(response, ErrorCode.UNAUTHORIZED, "开放回调鉴权失败", traceId);
            return;
        }
        long timestampEpochSec;
        try {
            timestampEpochSec = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            auditFailed(appKey, "reason=INVALID_TIMESTAMP");
            writeError(response, ErrorCode.UNAUTHORIZED, "开放回调鉴权失败", traceId);
            return;
        }
        if (!openSignatureVerifier.isTimestampWithinWindow(timestampEpochSec)) {
            auditFailed(appKey, "reason=TIMESTAMP_OUT_OF_WINDOW");
            writeError(response, ErrorCode.UNAUTHORIZED, "开放回调鉴权失败", traceId);
            return;
        }

        Optional<ChannelConfigEntity> channelOpt = channelConfigService.findActiveMallWebhookByAppKey(appKey);
        if (channelOpt.isEmpty()) {
            auditFailed(appKey, "reason=CHANNEL_NOT_FOUND");
            writeError(response, ErrorCode.UNAUTHORIZED, "开放回调鉴权失败", traceId);
            return;
        }
        ChannelConfigEntity channel = channelOpt.get();

        String secret;
        try {
            secret = piiCryptoService.decrypt(channel.getSecretEncrypted());
        } catch (IllegalArgumentException | IllegalStateException e) {
            auditFailed(appKey, "reason=CHANNEL_SECRET_UNREADABLE");
            writeError(response, ErrorCode.UNAUTHORIZED, "开放回调鉴权失败", traceId);
            return;
        }

        String path = pathWithinApplication(request);
        boolean signatureValid = openSignatureVerifier.verify(
                secret, request.getMethod(), path, timestamp, nonce, cachedRequest.getCachedBody(), signature);
        if (!signatureValid) {
            auditFailed(appKey, "reason=SIGNATURE_MISMATCH");
            writeError(response, ErrorCode.UNAUTHORIZED, "开放回调鉴权失败", traceId);
            return;
        }

        try {
            openNonceReplayGuard.consumeOrReject(channel.getTenantId(), channel.getChannelCode(), nonce);
        } catch (BusinessException e) {
            ErrorCode errorCode = e.getErrorCode();
            if (errorCode == ErrorCode.UNAUTHORIZED) {
                auditFailed(appKey, "reason=NONCE_REPLAYED");
            }
            writeError(response, errorCode, e.getMessage(), traceId);
            return;
        }

        if (!tenantQueryFacade.isTenantActive(channel.getTenantId())) {
            writeError(response, ErrorCode.TENANT_SUSPENDED, ErrorCode.TENANT_SUSPENDED.message(), traceId);
            return;
        }

        TenantContext.setTenantId(channel.getTenantId());
        OpenCallbackContext.set(new OpenCallbackPrincipal(
                channel.getTenantId(),
                channel.getId(),
                channel.getChannelCode(),
                channel.getAppKey(),
                eventId,
                nonce,
                timestampEpochSec));
        try {
            filterChain.doFilter(cachedRequest, response);
        } finally {
            OpenCallbackContext.clear();
            TenantContext.clear();
        }
    }

    private static String validateHeaders(String appKey, String timestamp, String nonce,
                                          String eventId, String signature) {
        if (isBlankOrTooLong(appKey, MAX_APP_KEY_LENGTH)) {
            return "MISSING_OR_INVALID_" + HEADER_APP_KEY;
        }
        if (isBlankOrTooLong(timestamp, MAX_TIMESTAMP_LENGTH)) {
            return "MISSING_OR_INVALID_" + HEADER_TIMESTAMP;
        }
        if (isBlankOrTooLong(nonce, MAX_NONCE_LENGTH)) {
            return "MISSING_OR_INVALID_" + HEADER_NONCE;
        }
        if (isBlankOrTooLong(eventId, MAX_EVENT_ID_LENGTH)) {
            return "MISSING_OR_INVALID_" + HEADER_EVENT_ID;
        }
        if (isBlankOrTooLong(signature, MAX_SIGNATURE_LENGTH)) {
            return "MISSING_OR_INVALID_" + HEADER_SIGNATURE;
        }
        return null;
    }

    private static boolean isBlankOrTooLong(String value, int maxLength) {
        return value == null || value.isBlank() || value.length() > maxLength;
    }

    private static String pathWithinApplication(HttpServletRequest request) {
        RequestPath requestPath = ServletRequestPathUtils.hasParsedRequestPath(request)
                ? ServletRequestPathUtils.getParsedRequestPath(request)
                : ServletRequestPathUtils.parse(request);
        return requestPath.pathWithinApplication().value();
    }

    private static void auditFailed(String appKey, String detail) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, CHANNEL_OPEN, null, null, ACTION_AUTH, TARGET_TYPE,
                appKey == null ? "" : appKey, RESULT_FAILED, null, detail));
    }

    private void writeError(HttpServletResponse response, ErrorCode errorCode, String message, String traceId)
            throws IOException {
        response.setStatus(errorCode.httpStatus());
        response.setContentType(CONTENT_TYPE_JSON_UTF8);
        response.setCharacterEncoding("UTF-8");
        ApiResponse<Void> body = ApiResponse.failure(
                errorCode.code(), message == null ? errorCode.message() : message, traceId);
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
