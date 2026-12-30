package com.ld.dms.settlement.api;

import com.ld.dms.common.page.PageResult;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantAccountListQuery;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;

/**
 * 租户结算只读查询 Facade：账户四桶、提现与打款执行单分页检索及概览计数，只读不写库、单页上限 50，
 * 提现视图仅返回脱敏收款信息。
 */
public interface SettlementQueryFacade {

    int MAX_PAGE_SIZE = 50;

    PageResult<SettlementAccountView> pageAccounts(long tenantId, TenantAccountListQuery query);

    PageResult<WithdrawalSummaryView> pageWithdrawals(long tenantId, TenantWithdrawalListQuery query);

    PageResult<PayoutOrderView> pagePayouts(long tenantId, TenantPayoutListQuery query);

    SettlementOverviewStats getOverviewStats(long tenantId);
}
