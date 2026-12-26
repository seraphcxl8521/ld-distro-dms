package com.ld.dms.app.health;

import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 内网健康探针：/internal/health/liveness 与 /internal/health/readiness。
 */
@RestController
@RequestMapping("/internal/health")
public class HealthProbeController {

    @GetMapping("/liveness")
    public ApiResponse<Map<String, String>> liveness(HttpServletRequest request) {
        return ApiResponse.success(Map.of("status", "UP"), request.getHeader(TraceConstants.TRACE_ID_HEADER));
    }

    @GetMapping("/readiness")
    public ApiResponse<Map<String, String>> readiness(HttpServletRequest request) {
        return ApiResponse.success(Map.of("status", "READY"), request.getHeader(TraceConstants.TRACE_ID_HEADER));
    }
}
