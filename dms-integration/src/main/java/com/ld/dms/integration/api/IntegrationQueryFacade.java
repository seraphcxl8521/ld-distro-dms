package com.ld.dms.integration.api;

import com.ld.dms.common.page.PageResult;
import com.ld.dms.integration.application.callback.CallbackLogItemView;
import com.ld.dms.integration.application.callback.CallbackLogQuery;

/**
 * 集成交互只读查询 Facade：分页查询开放回调失败日志摘要（不含回调原文、结果摘要、渠道密钥或签名）。
 */
public interface IntegrationQueryFacade {

    int MAX_PAGE_SIZE = 50;

    PageResult<CallbackLogItemView> pageFailedCallbacks(long tenantId, CallbackLogQuery query);
}
