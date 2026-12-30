package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.integration.application.callback.CallbackLogDetailView;
import com.ld.dms.integration.application.callback.CallbackLogItemView;
import com.ld.dms.integration.application.callback.CallbackLogQuery;
import com.ld.dms.integration.application.callback.CallbackLogTransactionService;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackProcessStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/tenant/v1/integration/callbacks")
public class TenantIntegrationCallbackController {

    private final CallbackLogTransactionService callbackLogTransactionService;

    public TenantIntegrationCallbackController(CallbackLogTransactionService callbackLogTransactionService) {
        this.callbackLogTransactionService = callbackLogTransactionService;
    }

    @SaCheckPermission(value = "tenant:setting:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<PageResult<CallbackLogItemView>> listCallbacks(
            @RequestParam(required = false) String channelCode,
            @RequestParam(required = false) CallbackEventType eventType,
            @RequestParam(required = false) CallbackProcessStatus processStatus,
            @RequestParam(required = false) String eventId,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        CallbackLogQuery query = new CallbackLogQuery(channelCode, eventType, processStatus, eventId,
                from, to, sortBy, sortDir, page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? callbackLogTransactionService.pageCallbacks(query, false)
                : callbackLogTransactionService.pageCallbacks(query));
    }

    @SaCheckPermission(value = "tenant:setting:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}")
    public ApiResponse<CallbackLogDetailView> getCallbackDetail(@PathVariable long id) {
        return TenantControllerSupport.success(callbackLogTransactionService.getCallbackDetail(id));
    }
}
