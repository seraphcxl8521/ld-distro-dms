package com.ld.dms.integration.application.callback;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.integration.api.IntegrationQueryFacade;
import com.ld.dms.integration.domain.CallbackProcessStatus;
import org.springframework.stereotype.Service;

/**
 * 集成交互只读查询 Facade：固定筛选 FAILED 回调日志并复用列表项视图（不含原文与结果摘要）。
 */
@Service
public class IntegrationQueryFacadeImpl implements IntegrationQueryFacade {

    private static final CallbackLogQuery EMPTY_QUERY =
            new CallbackLogQuery(null, null, null, null, null, null, null, null, 1, 20);

    private final CallbackLogTransactionService callbackLogTransactionService;

    public IntegrationQueryFacadeImpl(CallbackLogTransactionService callbackLogTransactionService) {
        this.callbackLogTransactionService = callbackLogTransactionService;
    }

    @Override
    public PageResult<CallbackLogItemView> pageFailedCallbacks(long tenantId, CallbackLogQuery query) {
        if (tenantId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "tenantId 必须大于 0");
        }
        CallbackLogQuery q = query == null ? EMPTY_QUERY : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize());
        if (page.pageNo() < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (page.pageSize() < 1 || page.pageSize() > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageSize 必须在 1 到 50 之间");
        }
        CallbackLogQuery normalized = new CallbackLogQuery(
                q.channelCode(), q.eventType(), CallbackProcessStatus.FAILED, q.eventId(),
                q.from(), q.to(), q.sortBy(), q.sortDir(), page.pageNo(), page.pageSize());
        return TenantContext.runInTenant(tenantId,
                () -> callbackLogTransactionService.pageCallbacks(normalized));
    }
}
