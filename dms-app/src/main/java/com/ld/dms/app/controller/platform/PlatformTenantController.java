package com.ld.dms.app.controller.platform;

import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantDetailView;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 平台端租户生命周期与跨租户运维接口：/api/platform/v1/tenants。
 */
@RestController
@RequestMapping("/api/platform/v1/tenants")
public class PlatformTenantController {

    private final PlatformTenantService platformTenantService;

    public PlatformTenantController(PlatformTenantService platformTenantService) {
        this.platformTenantService = platformTenantService;
    }

    @GetMapping
    public ApiResponse<PageResult<TenantDetailView>> list(@RequestParam(required = false) Integer pageNo,
                                                          @RequestParam(required = false) Integer pageSize,
                                                          @RequestParam(required = false) String keyword,
                                                          @RequestParam(required = false) TenantStatus status) {
        return ApiResponse.success(
                platformTenantService.listTenants(PageQuery.of(pageNo, pageSize), keyword, status), traceId());
    }

    @GetMapping("/{id}")
    public ApiResponse<TenantDetailView> detail(@PathVariable long id) {
        return ApiResponse.success(platformTenantService.getTenantDetail(id), traceId());
    }

    @PostMapping
    public ApiResponse<TenantProvisionResult> create(@Valid @RequestBody CreateTenantRequest request,
                                                     HttpServletRequest httpRequest) {
        return ApiResponse.success(
                platformTenantService.createTenant(request.toCommand(), operatorId(), clientIp(httpRequest)),
                traceId());
    }

    @PutMapping("/{id}")
    public ApiResponse<TenantDetailView> update(@PathVariable long id,
                                                @Valid @RequestBody UpdateTenantRequest request,
                                                HttpServletRequest httpRequest) {
        return ApiResponse.success(
                platformTenantService.updateTenant(id, request.toCommand(), operatorId(), clientIp(httpRequest)),
                traceId());
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<TenantDetailView> updateStatus(@PathVariable long id,
                                                      @Valid @RequestBody UpdateTenantStatusRequest request,
                                                      HttpServletRequest httpRequest) {
        return ApiResponse.success(
                platformTenantService.updateTenantStatus(id, request.status(), operatorId(), clientIp(httpRequest)),
                traceId());
    }

    @GetMapping("/{id}/setting")
    public ApiResponse<TenantSettingSnapshot> getSetting(@PathVariable long id) {
        return ApiResponse.success(platformTenantService.getTenantSetting(id), traceId());
    }

    @PutMapping("/{id}/setting")
    public ApiResponse<TenantSettingSnapshot> updateSetting(@PathVariable long id,
                                                            @Valid @RequestBody TenantSettingRequest request,
                                                            HttpServletRequest httpRequest) {
        return ApiResponse.success(
                platformTenantService.updateTenantSetting(id, request.toCommand(), operatorId(), clientIp(httpRequest)),
                traceId());
    }

    @PostMapping("/{id}/admins/{userId}/reset-password")
    public ApiResponse<Void> resetAdminPassword(@PathVariable long id,
                                                @PathVariable long userId,
                                                @Valid @RequestBody ResetPasswordRequest request,
                                                HttpServletRequest httpRequest) {
        platformTenantService.resetTenantAdminPassword(id, userId, request.newPassword(),
                operatorId(), clientIp(httpRequest));
        return ApiResponse.success(null, traceId());
    }

    @PostMapping("/{id}/force-kickout")
    public ApiResponse<Map<String, Integer>> forceKickout(@PathVariable long id, HttpServletRequest httpRequest) {
        int kicked = platformTenantService.forceKickoutTenant(id, operatorId(), clientIp(httpRequest));
        return ApiResponse.success(Map.of("kickedCount", kicked), traceId());
    }

    private static long operatorId() {
        return IamStpKit.PLATFORM.getLoginIdAsLong();
    }

    private static String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

    private static String traceId() {
        return MDC.get(TraceConstants.MDC_TRACE_ID);
    }
}
