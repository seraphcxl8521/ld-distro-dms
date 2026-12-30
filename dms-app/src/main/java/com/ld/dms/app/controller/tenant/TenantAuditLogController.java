package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.app.audit.AuditLogItemView;
import com.ld.dms.app.audit.AuditLogQuery;
import com.ld.dms.app.audit.AuditLogQueryService;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * 租户端操作日志只读查询：仅返回当前租户 tenant_id 的审计记录。
 */
@RestController
@RequestMapping("/api/tenant/v1/audit-logs")
public class TenantAuditLogController {

    private final AuditLogQueryService auditLogQueryService;

    public TenantAuditLogController(AuditLogQueryService auditLogQueryService) {
        this.auditLogQueryService = auditLogQueryService;
    }

    @SaCheckPermission(value = "audit:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<PageResult<AuditLogItemView>> listAuditLogs(
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        AuditLogQuery query = new AuditLogQuery(operatorId, channel, action, result, from, to,
                sortBy, sortDir, page.pageNo(), page.pageSize());
        long tenantId = TenantContext.requireTenantId();
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? auditLogQueryService.pageTenantLogs(tenantId, query, false)
                : auditLogQueryService.pageTenantLogs(tenantId, query));
    }
}
