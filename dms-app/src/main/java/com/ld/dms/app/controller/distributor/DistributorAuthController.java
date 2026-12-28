package com.ld.dms.app.controller.distributor;

import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.distributor.application.portal.DistributorAuthService;
import com.ld.dms.distributor.application.portal.DistributorChangePasswordCommand;
import com.ld.dms.distributor.application.portal.DistributorLoginCommand;
import com.ld.dms.distributor.application.portal.DistributorLoginResult;
import com.ld.dms.distributor.application.portal.DistributorRegisterCommand;
import com.ld.dms.distributor.application.portal.DistributorRegisterResult;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/distributor/v1/auth")
public class DistributorAuthController {

    private final DistributorAuthService distributorAuthService;

    public DistributorAuthController(DistributorAuthService distributorAuthService) {
        this.distributorAuthService = distributorAuthService;
    }

    @PostMapping("/register")
    public ApiResponse<DistributorRegisterResult> register(@Valid @RequestBody DistributorRegisterRequest request,
                                                           HttpServletRequest httpRequest) {
        DistributorRegisterResult result = distributorAuthService.register(
                new DistributorRegisterCommand(request.tenantCode(), request.mobile(), request.password(),
                        request.nickname(), request.inviteCode()),
                DistributorControllerSupport.clientIp(httpRequest));
        return DistributorControllerSupport.success(result);
    }

    @PostMapping("/login")
    public ApiResponse<DistributorLoginResult> login(@Valid @RequestBody DistributorLoginRequest request,
                                                     HttpServletRequest httpRequest) {
        DistributorLoginResult result = distributorAuthService.login(
                new DistributorLoginCommand(request.tenantCode(), request.mobile(), request.password()),
                DistributorControllerSupport.clientIp(httpRequest));
        return DistributorControllerSupport.success(result);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        distributorAuthService.logout(distributorId);
        return DistributorControllerSupport.success(null);
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody DistributorChangePasswordRequest request,
                                            HttpServletRequest httpRequest) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        distributorAuthService.changePassword(distributorId,
                new DistributorChangePasswordCommand(request.oldPassword(), request.newPassword()),
                DistributorControllerSupport.clientIp(httpRequest));
        return DistributorControllerSupport.success(null);
    }
}
