package com.ld.dms.app.controller.tenant;

import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.tenant.application.tenant.TenantAuthService;
import com.ld.dms.tenant.application.tenant.TenantCurrentUserView;
import com.ld.dms.tenant.application.tenant.TenantLoginResult;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tenant/v1/auth")
public class TenantAuthController {

    private final TenantAuthService tenantAuthService;

    public TenantAuthController(TenantAuthService tenantAuthService) {
        this.tenantAuthService = tenantAuthService;
    }

    @PostMapping("/login")
    public ApiResponse<TenantLoginResult> login(@Valid @RequestBody TenantLoginRequest request,
                                                HttpServletRequest httpRequest) {
        TenantLoginResult result = tenantAuthService.login(request.tenantCode(), request.username(),
                request.password(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(result);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest httpRequest) {
        long userId = IamStpKit.TENANT.getLoginIdAsLong();
        tenantAuthService.logout(userId, TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }

    @GetMapping("/me")
    public ApiResponse<TenantCurrentUserView> me() {
        return TenantControllerSupport.success(
                tenantAuthService.currentUser(IamStpKit.TENANT.getLoginIdAsLong()));
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                            HttpServletRequest httpRequest) {
        long userId = IamStpKit.TENANT.getLoginIdAsLong();
        tenantAuthService.changePassword(userId, request.oldPassword(), request.newPassword(),
                TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }
}
