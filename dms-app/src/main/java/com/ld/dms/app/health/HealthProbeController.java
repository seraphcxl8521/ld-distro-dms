package com.ld.dms.app.health;

import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.health.CompositeHealth;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 内网健康探针：/internal/health/liveness 与 /internal/health/readiness。
 * readiness 通过 Actuator HealthEndpoint 真实探测 MySQL、Redis 等核心依赖；
 * 响应仅返回组件状态码，不输出连接串、密码或异常堆栈。
 */
@RestController
@RequestMapping("/internal/health")
public class HealthProbeController {

    private static final Logger log = LoggerFactory.getLogger(HealthProbeController.class);
    private static final int NOT_READY_CODE = 50300;
    private static final String NOT_READY_MESSAGE = "服务未就绪";

    private final ObjectProvider<HealthEndpoint> healthEndpointProvider;

    public HealthProbeController(ObjectProvider<HealthEndpoint> healthEndpointProvider) {
        this.healthEndpointProvider = healthEndpointProvider;
    }

    @GetMapping("/liveness")
    public ApiResponse<Map<String, String>> liveness(HttpServletRequest request) {
        return ApiResponse.success(Map.of("status", "UP"), traceId(request));
    }

    @GetMapping("/readiness")
    public ResponseEntity<ApiResponse<Map<String, Object>>> readiness(HttpServletRequest request) {
        String traceId = traceId(request);
        try {
            HealthEndpoint healthEndpoint = healthEndpointProvider.getIfAvailable();
            if (healthEndpoint == null) {
                return notReady(traceId, Map.of());
            }
            HealthComponent health = healthEndpoint.health();
            Map<String, String> components = componentStatuses(health);
            if (Status.UP.equals(health.getStatus())) {
                return ResponseEntity.ok(ApiResponse.success(readyPayload(components), traceId));
            }
            return notReady(traceId, components);
        } catch (RuntimeException ex) {
            log.error("Readiness probe failed, traceId={}, error={}", traceId, ex.getClass().getSimpleName());
            return notReady(traceId, Map.of());
        }
    }

    private static Map<String, Object> readyPayload(Map<String, String> components) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "READY");
        data.put("components", components);
        return data;
    }

    private static ResponseEntity<ApiResponse<Map<String, Object>>> notReady(
            String traceId, Map<String, String> components) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "NOT_READY");
        data.put("components", components);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ApiResponse<>(NOT_READY_CODE, NOT_READY_MESSAGE, data, traceId));
    }

    private static Map<String, String> componentStatuses(HealthComponent health) {
        if (!(health instanceof CompositeHealth composite)) {
            return Map.of();
        }
        Map<String, String> statuses = new TreeMap<>();
        composite.getComponents().forEach((name, component) -> statuses.put(name, component.getStatus().getCode()));
        return statuses;
    }

    private static String traceId(HttpServletRequest request) {
        return request.getHeader(TraceConstants.TRACE_ID_HEADER);
    }
}
