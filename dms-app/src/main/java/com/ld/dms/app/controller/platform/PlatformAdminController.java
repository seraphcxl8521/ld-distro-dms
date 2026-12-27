package com.ld.dms.app.controller.platform;

import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.tenant.application.platform.CreatePlatformAdminCommand;
import com.ld.dms.tenant.application.platform.PlatformAdminService;
import com.ld.dms.tenant.application.platform.PlatformAdminView;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台超管账号管理接口：/api/platform/v1/admins。
 */
@RestController
@RequestMapping("/api/platform/v1/admins")
public class PlatformAdminController {

    private final PlatformAdminService platformAdminService;

    public PlatformAdminController(PlatformAdminService platformAdminService) {
        this.platformAdminService = platformAdminService;
    }

    @GetMapping
    public ApiResponse<PageResult<PlatformAdminView>> list(@RequestParam(required = false) Integer pageNo,
                                                           @RequestParam(required = false) Integer pageSize,
                                                           @RequestParam(required = false) String keyword,
                                                           @RequestParam(required = false) UserStatus status) {
        return ApiResponse.success(
                platformAdminService.listAdmins(PageQuery.of(pageNo, pageSize), keyword, status), traceId());
    }

    @PostMapping
    public ApiResponse<PlatformAdminView> create(@Valid @RequestBody CreatePlatformAdminRequest request,
                                                 HttpServletRequest httpRequest) {
        CreatePlatformAdminCommand command =
                new CreatePlatformAdminCommand(request.username(), request.password(), request.mobile());
        return ApiResponse.success(platformAdminService.createAdmin(command, operatorId(), clientIp(httpRequest)),
                traceId());
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<PlatformAdminView> updateStatus(@PathVariable long id,
                                                       @Valid @RequestBody UpdateAdminStatusRequest request,
                                                       HttpServletRequest httpRequest) {
        return ApiResponse.success(
                platformAdminService.updateStatus(id, request.status(), operatorId(), clientIp(httpRequest)),
                traceId());
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable long id, HttpServletRequest httpRequest) {
        platformAdminService.softDelete(id, operatorId(), clientIp(httpRequest));
        return ApiResponse.success(null, traceId());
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
