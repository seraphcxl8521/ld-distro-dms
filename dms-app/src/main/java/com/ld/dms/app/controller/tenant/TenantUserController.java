package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.tenant.application.tenant.CreateTenantUserCommand;
import com.ld.dms.tenant.application.tenant.TenantUserService;
import com.ld.dms.tenant.application.tenant.TenantUserView;
import com.ld.dms.tenant.application.tenant.UpdateTenantUserCommand;
import com.ld.dms.tenant.domain.UserStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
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

@RestController
@RequestMapping("/api/tenant/v1/users")
public class TenantUserController {

    private final TenantUserService tenantUserService;

    public TenantUserController(TenantUserService tenantUserService) {
        this.tenantUserService = tenantUserService;
    }

    @SaCheckPermission(value = "iam:user:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<PageResult<TenantUserView>> listUsers(@RequestParam(required = false) Integer pageNo,
                                                             @RequestParam(required = false) Integer pageSize,
                                                             @RequestParam(required = false) String keyword,
                                                             @RequestParam(required = false) UserStatus status) {
        return TenantControllerSupport.success(
                tenantUserService.listUsers(PageQuery.of(pageNo, pageSize), keyword, status));
    }

    @SaCheckPermission(value = "iam:user:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping
    public ApiResponse<Map<String, Long>> createUser(@Valid @RequestBody CreateUserRequest request,
                                                     HttpServletRequest httpRequest) {
        long userId = tenantUserService.createUser(
                new CreateTenantUserCommand(request.username(), request.password(), request.mobile(), request.roleIds()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(Map.of("id", userId));
    }

    @SaCheckPermission(value = "iam:user:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping("/{id}")
    public ApiResponse<Void> updateUser(@PathVariable long id,
                                        @Valid @RequestBody UpdateUserRequest request,
                                        HttpServletRequest httpRequest) {
        tenantUserService.updateUser(id,
                new UpdateTenantUserCommand(request.mobile(), request.roleIds()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "iam:user:write", type = IamStpKit.TYPE_TENANT)
    @PatchMapping("/{id}/status")
    public ApiResponse<Void> updateUserStatus(@PathVariable long id,
                                              @Valid @RequestBody UpdateUserStatusRequest request,
                                              HttpServletRequest httpRequest) {
        tenantUserService.updateUserStatus(id, request.status(),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "iam:user:write", type = IamStpKit.TYPE_TENANT)
    @DeleteMapping("/{id}")
    public ApiResponse<Void> softDeleteUser(@PathVariable long id, HttpServletRequest httpRequest) {
        tenantUserService.softDeleteUser(id, IamStpKit.TENANT.getLoginIdAsLong(),
                TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "iam:user:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/reset-password")
    public ApiResponse<Void> resetPassword(@PathVariable long id,
                                           @Valid @RequestBody ResetPasswordRequest request,
                                           HttpServletRequest httpRequest) {
        tenantUserService.resetPassword(id, request.newPassword(),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "pii:decrypt", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}/mobile")
    public ApiResponse<Map<String, String>> decryptUserMobile(@PathVariable long id, HttpServletRequest httpRequest) {
        String mobile = tenantUserService.decryptUserMobile(id, IamStpKit.TENANT.getLoginIdAsLong(),
                TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(Map.of("mobile", mobile));
    }
}
