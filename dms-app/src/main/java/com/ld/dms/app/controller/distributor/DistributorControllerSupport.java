package com.ld.dms.app.controller.distributor;

import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

/**
 * 分销商端 Controller 包内公共辅助：统一响应 traceId 与客户端 IP 提取。
 */
final class DistributorControllerSupport {

    private DistributorControllerSupport() {
    }

    static String clientIp(HttpServletRequest request) {
        return request == null ? null : request.getRemoteAddr();
    }

    static <T> ApiResponse<T> success(T data) {
        return ApiResponse.success(data, MDC.get(TraceConstants.MDC_TRACE_ID));
    }
}
