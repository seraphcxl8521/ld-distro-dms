package com.ld.dms.app.web;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.mcp.gateway.AgentRateLimitException;
import com.ld.dms.app.export.ExportRateLimitException;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：按 006 契约映射语义化 HTTP 状态码与 ErrorCode，traceId 取自 MDC。
 * 未预期异常仅记录服务端日志，响应体不泄露堆栈、SQL 或敏感信息。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex,
                                                                     HttpServletRequest request) {
        clearProducibleMediaTypes(request);
        ErrorCode errorCode = ex.getErrorCode();
        return jsonResponse(errorCode.httpStatus())
                .body(ApiResponse.failure(errorCode.code(), ex.getMessage(), traceId()));
    }

    @ExceptionHandler(ExportRateLimitException.class)
    public ResponseEntity<ApiResponse<Void>> handleExportRateLimit(ExportRateLimitException ex) {
        ErrorCode errorCode = ErrorCode.TOO_MANY_REQUESTS;
        return ResponseEntity.status(errorCode.httpStatus())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(ApiResponse.failure(errorCode.code(), ex.getMessage(), traceId()));
    }

    @ExceptionHandler(AgentRateLimitException.class)
    public ResponseEntity<ApiResponse<Void>> handleAgentRateLimit(AgentRateLimitException ex,
                                                                  HttpServletRequest request) {
        clearProducibleMediaTypes(request);
        ErrorCode errorCode = ErrorCode.TOO_MANY_REQUESTS;
        return jsonResponse(errorCode.httpStatus())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(ApiResponse.failure(errorCode.code(), ex.getMessage(), traceId()));
    }

    @ExceptionHandler(AiException.class)
    public ResponseEntity<ApiResponse<Void>> handleAiException(AiException ex, HttpServletRequest request) {
        clearProducibleMediaTypes(request);
        int status = ex.getCode() >= 400 && ex.getCode() <= 599 ? ex.getCode() : HttpStatus.INTERNAL_SERVER_ERROR.value();
        if (status >= 500) {
            log.error("Ai exception, status={}, traceId={}", status, traceId(), ex);
        } else {
            log.debug("Ai exception, status={}, traceId={}, message={}", status, traceId(), ex.getMessage());
        }
        return jsonResponse(status)
                .body(ApiResponse.failure(status * 100, ex.getMessage(), traceId()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        return badRequest(firstFieldError(ex));
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResponse<Void>> handleBindException(BindException ex) {
        return badRequest(firstFieldError(ex));
    }

    @ExceptionHandler({ConstraintViolationException.class, MissingServletRequestParameterException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            IllegalArgumentException.class})
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception ex) {
        return badRequest(null);
    }

    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotLogin(NotLoginException ex) {
        ErrorCode errorCode = ErrorCode.UNAUTHORIZED;
        return build(errorCode.httpStatus(), errorCode.code(), errorCode.message());
    }

    @ExceptionHandler({NotPermissionException.class, NotRoleException.class})
    public ResponseEntity<ApiResponse<Void>> handleNotPermission(Exception ex) {
        ErrorCode errorCode = ErrorCode.FORBIDDEN;
        return build(errorCode.httpStatus(), errorCode.code(), errorCode.message());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFound(NoResourceFoundException ex) {
        ErrorCode errorCode = ErrorCode.NOT_FOUND;
        return build(errorCode.httpStatus(), errorCode.code(), errorCode.message());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return build(405, 40500, "请求方法不支持");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(Exception ex) {
        log.error("Unhandled exception, traceId={}", traceId(), ex);
        ErrorCode errorCode = ErrorCode.INTERNAL_ERROR;
        return build(errorCode.httpStatus(), errorCode.code(), errorCode.message());
    }

    private static String firstFieldError(BindException ex) {
        return ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .orElse(null);
    }

    private static ResponseEntity<ApiResponse<Void>> badRequest(String message) {
        ErrorCode errorCode = ErrorCode.BAD_REQUEST;
        return build(errorCode.httpStatus(), errorCode.code(), message != null ? message : errorCode.message());
    }

    private static ResponseEntity<ApiResponse<Void>> build(int httpStatus, int code, String message) {
        return ResponseEntity.status(httpStatus)
                .body(ApiResponse.failure(code, message, traceId()));
    }

    private static ResponseEntity.BodyBuilder jsonResponse(int httpStatus) {
        return ResponseEntity.status(httpStatus).contentType(MediaType.APPLICATION_JSON);
    }

    /**
     * 清除 HandlerMapping 的 produces 约束，避免 text/event-stream 端点在异常时返回空体或 406。
     */
    private static void clearProducibleMediaTypes(HttpServletRequest request) {
        request.removeAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE);
    }

    private static String traceId() {
        return MDC.get(TraceConstants.MDC_TRACE_ID);
    }
}
