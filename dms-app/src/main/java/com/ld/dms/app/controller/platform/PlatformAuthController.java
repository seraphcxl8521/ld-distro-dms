package com.ld.dms.app.controller.platform;

import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.tenant.application.platform.PlatformAdminView;
import com.ld.dms.tenant.application.platform.PlatformAuthService;
import com.ld.dms.tenant.application.platform.PlatformLoginResult;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台端认证接口：/api/platform/v1/auth。
 */
@RestController
@RequestMapping("/api/platform/v1/auth")
public class PlatformAuthController {

    private final PlatformAuthService platformAuthService;

    public PlatformAuthController(PlatformAuthService platformAuthService) {
        this.platformAuthService = platformAuthService;
    }

    @PostMapping("/login")
    public ApiResponse<PlatformLoginResult> login(@Valid @RequestBody PlatformLoginRequest request,
                                                  HttpServletRequest httpRequest) {
        return ApiResponse.success(
                platformAuthService.login(request.username(), request.password(), clientIp(httpRequest)),
                traceId());
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest httpRequest) {
        platformAuthService.logout(IamStpKit.PLATFORM.getLoginIdAsLong(), clientIp(httpRequest));
        return ApiResponse.success(null, traceId());
    }

    @GetMapping("/me")
    public ApiResponse<PlatformAdminView> me() {
        return ApiResponse.success(platformAuthService.currentAdmin(IamStpKit.PLATFORM.getLoginIdAsLong()), traceId());
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                            HttpServletRequest httpRequest) {
        platformAuthService.changePassword(IamStpKit.PLATFORM.getLoginIdAsLong(),
                request.oldPassword(), request.newPassword(), clientIp(httpRequest));
        return ApiResponse.success(null, traceId());
    }

    private static String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

    private static String traceId() {
        return MDC.get(TraceConstants.MDC_TRACE_ID);
    }
}
