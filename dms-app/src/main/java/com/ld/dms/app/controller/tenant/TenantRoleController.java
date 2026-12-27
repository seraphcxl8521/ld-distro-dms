package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.tenant.application.tenant.CreateRoleCommand;
import com.ld.dms.tenant.application.tenant.PermissionItemView;
import com.ld.dms.tenant.application.tenant.TenantRoleService;
import com.ld.dms.tenant.application.tenant.TenantRoleView;
import com.ld.dms.tenant.application.tenant.UpdateRoleCommand;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tenant/v1/roles")
public class TenantRoleController {

    private final TenantRoleService tenantRoleService;

    public TenantRoleController(TenantRoleService tenantRoleService) {
        this.tenantRoleService = tenantRoleService;
    }

    @SaCheckPermission(value = "iam:role:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/permissions")
    public ApiResponse<List<PermissionItemView>> listPermissionCatalog() {
        return TenantControllerSupport.success(tenantRoleService.listPermissionCatalog());
    }

    @SaCheckPermission(value = "iam:role:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<PageResult<TenantRoleView>> listRoles(@RequestParam(required = false) Integer pageNo,
                                                             @RequestParam(required = false) Integer pageSize,
                                                             @RequestParam(required = false) String keyword) {
        return TenantControllerSupport.success(
                tenantRoleService.listRoles(PageQuery.of(pageNo, pageSize), keyword));
    }

    @SaCheckPermission(value = "iam:role:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping
    public ApiResponse<Map<String, Long>> createRole(@Valid @RequestBody CreateRoleRequest request,
                                                     HttpServletRequest httpRequest) {
        long roleId = tenantRoleService.createRole(
                new CreateRoleCommand(request.roleCode(), request.roleName(), request.permissionCodes()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(Map.of("id", roleId));
    }

    @SaCheckPermission(value = "iam:role:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping("/{id}")
    public ApiResponse<Void> updateRole(@PathVariable long id,
                                        @Valid @RequestBody UpdateRoleRequest request,
                                        HttpServletRequest httpRequest) {
        tenantRoleService.updateRole(id,
                new UpdateRoleCommand(request.roleName(), request.permissionCodes()),
                IamStpKit.TENANT.getLoginIdAsLong(), TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }

    @SaCheckPermission(value = "iam:role:write", type = IamStpKit.TYPE_TENANT)
    @DeleteMapping("/{id}")
    public ApiResponse<Void> softDeleteRole(@PathVariable long id, HttpServletRequest httpRequest) {
        tenantRoleService.softDeleteRole(id, IamStpKit.TENANT.getLoginIdAsLong(),
                TenantControllerSupport.clientIp(httpRequest));
        return TenantControllerSupport.success(null);
    }
}
