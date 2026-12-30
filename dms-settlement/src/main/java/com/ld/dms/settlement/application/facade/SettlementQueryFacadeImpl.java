package com.ld.dms.settlement.application.facade;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.settlement.api.SettlementOverviewStats;
import com.ld.dms.settlement.api.SettlementQueryFacade;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantAccountListQuery;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantSettlementQueryService;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import org.springframework.stereotype.Service;

/**
 * 租户结算只读查询 Facade：复用租户端查询服务，调用前绑定 tenantId 上下文，只读路径不写库。
 */
@Service
public class SettlementQueryFacadeImpl implements SettlementQueryFacade {

    private final TenantSettlementQueryService tenantSettlementQueryService;

    public SettlementQueryFacadeImpl(TenantSettlementQueryService tenantSettlementQueryService) {
        this.tenantSettlementQueryService = tenantSettlementQueryService;
    }

    @Override
    public PageResult<SettlementAccountView> pageAccounts(long tenantId, TenantAccountListQuery query) {
        requireTenantId(tenantId);
        TenantAccountListQuery q = query == null
                ? new TenantAccountListQuery(null, null, null, 1, 20) : query;
        PageQuery page = validatePage(q.pageNo(), q.pageSize());
        TenantAccountListQuery normalized = new TenantAccountListQuery(
                q.distributorId(), q.status(), q.hasArrears(), page.pageNo(), page.pageSize());
        return TenantContext.runInTenant(tenantId,
                () -> tenantSettlementQueryService.listAccounts(tenantId, normalized));
    }

    @Override
    public PageResult<WithdrawalSummaryView> pageWithdrawals(long tenantId, TenantWithdrawalListQuery query) {
        requireTenantId(tenantId);
        TenantWithdrawalListQuery q = query == null
                ? new TenantWithdrawalListQuery(null, null, null, null, null, null, null, null, null, 1, 20)
                : query;
        PageQuery page = validatePage(q.pageNo(), q.pageSize());
        TenantWithdrawalListQuery normalized = new TenantWithdrawalListQuery(
                q.distributorId(), q.status(), q.payoutChannel(), q.withdrawNo(),
                q.timeField(), q.from(), q.to(), q.sortBy(), q.sortDir(), page.pageNo(), page.pageSize());
        return TenantContext.runInTenant(tenantId,
                () -> tenantSettlementQueryService.listWithdrawals(tenantId, normalized));
    }

    @Override
    public PageResult<PayoutOrderView> pagePayouts(long tenantId, TenantPayoutListQuery query) {
        requireTenantId(tenantId);
        TenantPayoutListQuery q = query == null
                ? new TenantPayoutListQuery(null, null, null, null, null, null, null, null, null, null, 1, 20)
                : query;
        PageQuery page = validatePage(q.pageNo(), q.pageSize());
        TenantPayoutListQuery normalized = new TenantPayoutListQuery(
                q.payoutNo(), q.withdrawalId(), q.payoutChannel(), q.status(), q.channelTradeNo(),
                q.timeField(), q.from(), q.to(), q.sortBy(), q.sortDir(), page.pageNo(), page.pageSize());
        return TenantContext.runInTenant(tenantId,
                () -> tenantSettlementQueryService.listPayouts(tenantId, normalized));
    }

    @Override
    public SettlementOverviewStats getOverviewStats(long tenantId) {
        requireTenantId(tenantId);
        return TenantContext.runInTenant(tenantId, () -> new SettlementOverviewStats(
                tenantSettlementQueryService.countAccounts(tenantId,
                        new TenantAccountListQuery(null, null, true, 1, 1)),
                tenantSettlementQueryService.countWithdrawals(tenantId,
                        new TenantWithdrawalListQuery(null, WithdrawalStatus.PENDING_REVIEW,
                                null, null, null, null, null, null, null, 1, 1)),
                tenantSettlementQueryService.countPayouts(tenantId,
                        new TenantPayoutListQuery(null, null, null, PayoutOrderStatus.PAY_FAILED,
                                null, null, null, null, null, null, 1, 1)),
                tenantSettlementQueryService.countPayouts(tenantId,
                        new TenantPayoutListQuery(null, null, null, PayoutOrderStatus.PAYING,
                                null, null, null, null, null, null, 1, 1))));
    }

    private static void requireTenantId(long tenantId) {
        if (tenantId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "tenantId 必须大于 0");
        }
    }

    private static PageQuery validatePage(int pageNo, int pageSize) {
        PageQuery page = new PageQuery(pageNo, pageSize);
        if (page.pageNo() < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (page.pageSize() < 1 || page.pageSize() > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageSize 必须在 1 到 50 之间");
        }
        return page;
    }
}
