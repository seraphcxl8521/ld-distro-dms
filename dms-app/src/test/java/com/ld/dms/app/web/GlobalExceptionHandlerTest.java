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
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @BeforeEach
    void putTraceId() {
        MDC.put(TraceConstants.MDC_TRACE_ID, "trace-abc");
    }

    @AfterEach
    void clearMdc() {
        MDC.remove(TraceConstants.MDC_TRACE_ID);
    }

    @Test
    void businessExceptionUsesErrorCodeHttpStatusAndMessage() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleBusinessException(new BusinessException(ErrorCode.TENANT_CODE_EXISTS, "租户编码已存在: acme"),
                        new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(response.getBody()).isEqualTo(
                new ApiResponse<>(ErrorCode.TENANT_CODE_EXISTS.code(), "租户编码已存在: acme", null, "trace-abc"));
    }

    @Test
    void exportRateLimitExceptionReturnsTooManyRequestsWithRetryAfterHeader() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleExportRateLimit(new ExportRateLimitException(9L));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("9");
        assertThat(response.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.TOO_MANY_REQUESTS.code(), "导出过于频繁，请 9 秒后重试", null, "trace-abc"));
    }

    @Test
    void exportRateLimitExceptionIsNotShadowedByBusinessExceptionHandlerInMockMvc() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ExportRateLimitController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(MockMvcRequestBuilders.get("/__test/export-rate-limit"))
                .andExpect(MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.RETRY_AFTER, "12"))
                .andExpect(MockMvcResultMatchers.jsonPath("$.code").value(ErrorCode.TOO_MANY_REQUESTS.code()));
    }

    @RestController
    static class ExportRateLimitController {

        @GetMapping("/__test/export-rate-limit")
        public String exportRateLimit() {
            throw new ExportRateLimitException(12L);
        }
    }

    @Test
    void aiExceptionMapsSemanticHttpStatusAndBusinessCode() {
        assertAiException(400, HttpStatus.BAD_REQUEST, 40000, "请求参数错误");
        assertAiException(401, HttpStatus.UNAUTHORIZED, 40100, "未认证");
        assertAiException(403, HttpStatus.FORBIDDEN, 40300, "无权限");
        assertAiException(404, HttpStatus.NOT_FOUND, 40400, "不存在");
        assertAiException(429, HttpStatus.TOO_MANY_REQUESTS, 42900, "请求过于频繁");
        assertAiException(500, HttpStatus.INTERNAL_SERVER_ERROR, 50000, "内部错误");
    }

    @Test
    void aiExceptionOutOfRangeCodeFallsBackToInternalServerError() {
        assertAiException(399, HttpStatus.INTERNAL_SERVER_ERROR, 50000, "越界低值");
        assertAiException(600, HttpStatus.INTERNAL_SERVER_ERROR, 50000, "越界高值");
        assertAiException(0, HttpStatus.INTERNAL_SERVER_ERROR, 50000, "越界零值");
    }

    @Test
    void agentRateLimitExceptionReturnsTooManyRequestsWithJsonContentType() {
        ResponseEntity<ApiResponse<Void>> response = handler.handleAgentRateLimit(
                new AgentRateLimitException(7L, "调用过于频繁"), new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("7");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(response.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.TOO_MANY_REQUESTS.code(), "调用过于频繁", null, "trace-abc"));
    }

    @Test
    void aiExceptionOnEventStreamEndpointWithEventStreamAcceptStillReturnsJsonBody() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new EventStreamErrorController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(MockMvcRequestBuilders.post("/__test/ai-stream-error")
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(MockMvcResultMatchers.status().isForbidden())
                .andExpect(MockMvcResultMatchers.content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(MockMvcResultMatchers.content().string(org.hamcrest.Matchers.containsString("40300")))
                .andExpect(MockMvcResultMatchers.jsonPath("$.code").value(40300))
                .andExpect(MockMvcResultMatchers.jsonPath("$.message").value("无权限"));

        mockMvc.perform(MockMvcRequestBuilders.post("/__test/ai-rate-limit")
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.RETRY_AFTER, "5"))
                .andExpect(MockMvcResultMatchers.content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(MockMvcResultMatchers.content().string(org.hamcrest.Matchers.containsString("42900")))
                .andExpect(MockMvcResultMatchers.jsonPath("$.code").value(42900))
                .andExpect(MockMvcResultMatchers.jsonPath("$.message").value("调用过于频繁"));

        mockMvc.perform(MockMvcRequestBuilders.post("/__test/business-stream-error")
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(MockMvcResultMatchers.status().isForbidden())
                .andExpect(MockMvcResultMatchers.content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(MockMvcResultMatchers.content().string(org.hamcrest.Matchers.containsString("40302")))
                .andExpect(MockMvcResultMatchers.jsonPath("$.code").value(40302))
                .andExpect(MockMvcResultMatchers.jsonPath("$.message").value("租户已停用"));
    }

    @RestController
    static class EventStreamErrorController {

        @PostMapping(value = "/__test/ai-stream-error", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        public String aiStreamError() {
            throw new AiException(403, "无权限");
        }

        @PostMapping(value = "/__test/ai-rate-limit", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        public String aiRateLimit() {
            throw new AgentRateLimitException(5L, "调用过于频繁");
        }

        @PostMapping(value = "/__test/business-stream-error", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        public String businessStreamError() {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
    }

    private void assertAiException(int sourceCode, HttpStatus expectedStatus, int expectedBusinessCode, String message) {
        ResponseEntity<ApiResponse<Void>> response = handler.handleAiException(
                new AiException(sourceCode, message), new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(expectedStatus);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(response.getBody()).isEqualTo(
                new ApiResponse<>(expectedBusinessCode, message, null, "trace-abc"));
    }

    @Test
    void validationExceptionReturnsFirstFieldErrorWithBadRequest() {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "req");
        binding.addError(new FieldError("req", "mobile", "手机号不能为空"));
        binding.addError(new FieldError("req", "name", "名称不能为空"));
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(null, binding);

        ResponseEntity<ApiResponse<Void>> response = handler.handleMethodArgumentNotValid(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo(
                new ApiResponse<>(ErrorCode.BAD_REQUEST.code(), "mobile: 手机号不能为空", null, "trace-abc"));
    }

    @Test
    void bindExceptionFallsBackToGenericBadRequestWhenNoFieldErrors() {
        BindException ex = new BindException(new BeanPropertyBindingResult(new Object(), "req"));

        ResponseEntity<ApiResponse<Void>> response = handler.handleBindException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.BAD_REQUEST.code(), ErrorCode.BAD_REQUEST.message(), null, "trace-abc"));
    }

    @Test
    void clientInputExceptionsReturnBadRequest() {
        assertBadRequest(handler.handleBadRequest(
                new ConstraintViolationException("invalid", Set.of())));
        assertBadRequest(handler.handleBadRequest(
                new MissingServletRequestParameterException("pageNo", "int")));
        assertBadRequest(handler.handleBadRequest(
                new HttpMessageNotReadableException("bad json")));
        assertBadRequest(handler.handleBadRequest(
                new MethodArgumentTypeMismatchException("abc", Long.class, "id", null, null)));
        assertBadRequest(handler.handleBadRequest(new IllegalArgumentException("bad enum")));
    }

    @Test
    void notLoginExceptionReturnsUnauthorized() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleNotLogin(NotLoginException.newInstance("tenant", "login", "no token", null));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.UNAUTHORIZED.code(), ErrorCode.UNAUTHORIZED.message(), null, "trace-abc"));
    }

    @Test
    void permissionAndRoleExceptionsReturnForbidden() {
        ResponseEntity<ApiResponse<Void>> permission =
                handler.handleNotPermission(new NotPermissionException("tenant:user:list", "tenant"));
        ResponseEntity<ApiResponse<Void>> role =
                handler.handleNotPermission(new NotRoleException("TENANT_ADMIN", "tenant"));

        assertThat(permission.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(permission.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.FORBIDDEN.code(), ErrorCode.FORBIDDEN.message(), null, "trace-abc"));
        assertThat(role.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(role.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.FORBIDDEN.code(), ErrorCode.FORBIDDEN.message(), null, "trace-abc"));
    }

    @Test
    void noResourceFoundReturnsNotFound() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleNoResourceFound(new NoResourceFoundException(HttpMethod.GET, "/api/no-such-path"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.NOT_FOUND.code(), ErrorCode.NOT_FOUND.message(), null, "trace-abc"));
    }

    @Test
    void methodNotSupportedExceptionReturnsMethodNotAllowed() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleMethodNotSupported(new HttpRequestMethodNotSupportedException("POST"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody()).isEqualTo(
                new ApiResponse<>(40500, "请求方法不支持", null, "trace-abc"));
        assertThat(response.getBody().traceId()).isNotNull();
    }

    @Test
    void unexpectedExceptionHidesInternalDetails() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleException(new IllegalStateException("SQL: select * from tnt_user where password='secret'"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.INTERNAL_ERROR.code(), ErrorCode.INTERNAL_ERROR.message(), null, "trace-abc"));
    }

    private static void assertBadRequest(ResponseEntity<ApiResponse<Void>> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo(new ApiResponse<>(
                ErrorCode.BAD_REQUEST.code(), ErrorCode.BAD_REQUEST.message(), null, "trace-abc"));
    }
}
