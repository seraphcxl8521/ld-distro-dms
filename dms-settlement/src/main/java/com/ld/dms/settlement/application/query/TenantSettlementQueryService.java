package com.ld.dms.settlement.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.query.SortDir;
import com.ld.dms.common.query.TimeRangeValidator;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 租户端只读结算查询服务：所有查询强制限定 tenant_id，只读路径不写库。
 */
@Service
public class TenantSettlementQueryService {

    private final SettlementAccountMapper settlementAccountMapper;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final WithdrawalRequestMapper withdrawalRequestMapper;
    private final PayoutOrderMapper payoutOrderMapper;

    public TenantSettlementQueryService(SettlementAccountMapper settlementAccountMapper,
                                        LedgerEntryMapper ledgerEntryMapper,
                                        WithdrawalRequestMapper withdrawalRequestMapper,
                                        PayoutOrderMapper payoutOrderMapper) {
        this.settlementAccountMapper = settlementAccountMapper;
        this.ledgerEntryMapper = ledgerEntryMapper;
        this.withdrawalRequestMapper = withdrawalRequestMapper;
        this.payoutOrderMapper = payoutOrderMapper;
    }

    public PageResult<SettlementAccountView> listAccounts(long tenantId, TenantAccountListQuery query) {
        return listAccounts(tenantId, query, true);
    }

    public PageResult<SettlementAccountView> listAccounts(long tenantId,
                                                          TenantAccountListQuery query,
                                                          boolean searchCount) {
        TenantAccountListQuery q = query == null
                ? new TenantAccountListQuery(null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();

        QueryWrapper<SettlementAccountEntity> wrapper = accountWrapper(tenantId, q)
                .orderByDesc("updated_at")
                .orderByDesc("id");
        Page<SettlementAccountEntity> pageResult = settlementAccountMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<SettlementAccountEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<SettlementAccountView> items = rows == null ? List.of()
                : rows.stream().map(SettlementViewConverter::toAccount).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public long countAccounts(long tenantId, TenantAccountListQuery query) {
        TenantAccountListQuery q = query == null
                ? new TenantAccountListQuery(null, null, null, 1, 20) : query;
        Long total = settlementAccountMapper.selectCount(accountWrapper(tenantId, q));
        return total == null ? 0L : total;
    }

    public SettlementAccountView getAccount(long tenantId, long distributorId) {
        SettlementAccountEntity account = settlementAccountMapper.selectOne(
                new QueryWrapper<SettlementAccountEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("distributor_id", distributorId));
        return account == null
                ? SettlementViewConverter.defaultAccount(tenantId, distributorId)
                : SettlementViewConverter.toAccount(account);
    }

    public PageResult<LedgerEntryView> listLedger(long tenantId, TenantLedgerListQuery query) {
        return listLedger(tenantId, query, true);
    }

    public PageResult<LedgerEntryView> listLedger(long tenantId, TenantLedgerListQuery query, boolean searchCount) {
        TenantLedgerListQuery q = query == null
                ? new TenantLedgerListQuery(null, null, null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        QueryWrapper<LedgerEntryEntity> wrapper = ledgerWrapper(tenantId, q);
        Page<LedgerEntryEntity> pageResult = ledgerEntryMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<LedgerEntryEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(SettlementViewConverter.toLedgerEntries(rows),
                totalCount, page.pageNo(), page.pageSize());
    }

    public long countLedger(long tenantId, TenantLedgerListQuery query) {
        Long total = ledgerEntryMapper.selectCount(ledgerWrapper(tenantId, query));
        return total == null ? 0L : total;
    }

    public List<LedgerEntryView> listLedgerBatch(long tenantId, TenantLedgerListQuery query,
                                                 int pageNo, int batchSize) {
        SettlementQuerySupport.validateBatch(pageNo, batchSize);
        Page<LedgerEntryEntity> pageResult = ledgerEntryMapper.selectPage(
                new Page<>(pageNo, batchSize, false), ledgerWrapper(tenantId, query));
        return SettlementViewConverter.toLedgerEntries(pageResult == null ? null : pageResult.getRecords());
    }

    public PageResult<WithdrawalSummaryView> listWithdrawals(long tenantId,
                                                             TenantWithdrawalListQuery query) {
        return listWithdrawals(tenantId, query, true);
    }

    public PageResult<WithdrawalSummaryView> listWithdrawals(long tenantId,
                                                             TenantWithdrawalListQuery query,
                                                             boolean searchCount) {
        TenantWithdrawalListQuery q = query == null
                ? new TenantWithdrawalListQuery(null, null, null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        QueryWrapper<WithdrawalRequestEntity> wrapper = withdrawalWrapper(tenantId, q);
        Page<WithdrawalRequestEntity> pageResult = withdrawalRequestMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<WithdrawalRequestEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(SettlementViewConverter.toWithdrawalSummaries(rows),
                totalCount, page.pageNo(), page.pageSize());
    }

    public long countWithdrawals(long tenantId, TenantWithdrawalListQuery query) {
        Long total = withdrawalRequestMapper.selectCount(withdrawalWrapper(tenantId, query));
        return total == null ? 0L : total;
    }

    public List<WithdrawalSummaryView> listWithdrawalsBatch(long tenantId, TenantWithdrawalListQuery query,
                                                            int pageNo, int batchSize) {
        SettlementQuerySupport.validateBatch(pageNo, batchSize);
        Page<WithdrawalRequestEntity> pageResult = withdrawalRequestMapper.selectPage(
                new Page<>(pageNo, batchSize, false), withdrawalWrapper(tenantId, query));
        return SettlementViewConverter.toWithdrawalSummaries(pageResult == null ? null : pageResult.getRecords());
    }

    public PageResult<PayoutOrderView> listPayouts(long tenantId, TenantPayoutListQuery query) {
        return listPayouts(tenantId, query, true);
    }

    public PageResult<PayoutOrderView> listPayouts(long tenantId, TenantPayoutListQuery query, boolean searchCount) {
        TenantPayoutListQuery q = query == null
                ? new TenantPayoutListQuery(null, null, null, null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        QueryWrapper<PayoutOrderEntity> wrapper = payoutWrapper(tenantId, q);
        Page<PayoutOrderEntity> pageResult = payoutOrderMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<PayoutOrderEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(SettlementViewConverter.toPayoutOrders(rows),
                totalCount, page.pageNo(), page.pageSize());
    }

    public long countPayouts(long tenantId, TenantPayoutListQuery query) {
        Long total = payoutOrderMapper.selectCount(payoutWrapper(tenantId, query));
        return total == null ? 0L : total;
    }

    public List<PayoutOrderView> listPayoutsBatch(long tenantId, TenantPayoutListQuery query,
                                                  int pageNo, int batchSize) {
        SettlementQuerySupport.validateBatch(pageNo, batchSize);
        Page<PayoutOrderEntity> pageResult = payoutOrderMapper.selectPage(
                new Page<>(pageNo, batchSize, false), payoutWrapper(tenantId, query));
        return SettlementViewConverter.toPayoutOrders(pageResult == null ? null : pageResult.getRecords());
    }

    public WithdrawalDetailView getWithdrawalDetail(long tenantId, long withdrawalId) {
        WithdrawalRequestEntity withdrawal = withdrawalRequestMapper.selectOne(
                new QueryWrapper<WithdrawalRequestEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", withdrawalId));
        if (withdrawal == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "提现申请不存在");
        }
        List<PayoutOrderEntity> attempts = payoutOrderMapper.selectList(
                new QueryWrapper<PayoutOrderEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("withdrawal_id", withdrawalId)
                        .orderByAsc("attempt_no")
                        .orderByAsc("id"));
        return new WithdrawalDetailView(
                SettlementViewConverter.toWithdrawalSummary(withdrawal),
                SettlementViewConverter.toPayoutOrders(attempts));
    }

    private static QueryWrapper<SettlementAccountEntity> accountWrapper(long tenantId, TenantAccountListQuery q) {
        return new QueryWrapper<SettlementAccountEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.status() != null, "status", q.status())
                .gt(Boolean.TRUE.equals(q.hasArrears()), "arrears_amount", 0)
                .eq(Boolean.FALSE.equals(q.hasArrears()), "arrears_amount", 0);
    }

    private static QueryWrapper<LedgerEntryEntity> ledgerWrapper(long tenantId, TenantLedgerListQuery q) {
        String timeColumn = SettlementQuerySupport.resolveTimeField(
                q.timeField(), SettlementQuerySupport.LedgerField.values());
        String sortColumn = SettlementQuerySupport.resolveSortBy(
                q.sortBy(), SettlementQuerySupport.LedgerField.values());
        SortDir sortDir = SortDir.parse(q.sortDir());
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        return new QueryWrapper<LedgerEntryEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.bizType() != null, "biz_type", q.bizType())
                .eq(q.bucket() != null, "bucket", q.bucket())
                .like(notBlank(q.bizNo()), "biz_no", trim(q.bizNo()))
                .ge(q.from() != null, timeColumn, q.from())
                .lt(q.to() != null, timeColumn, q.to())
                .orderBy(true, sortDir == SortDir.ASC, sortColumn)
                .orderBy(true, sortDir == SortDir.ASC, "id");
    }

    private static QueryWrapper<WithdrawalRequestEntity> withdrawalWrapper(long tenantId,
                                                                           TenantWithdrawalListQuery q) {
        String timeColumn = SettlementQuerySupport.resolveTimeField(
                q.timeField(), SettlementQuerySupport.WithdrawalField.values());
        String sortColumn = SettlementQuerySupport.resolveSortBy(
                q.sortBy(), SettlementQuerySupport.WithdrawalField.values());
        SortDir sortDir = SortDir.parse(q.sortDir());
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        return new QueryWrapper<WithdrawalRequestEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.status() != null, "status", q.status())
                .eq(q.payoutChannel() != null, "payout_channel", q.payoutChannel())
                .like(notBlank(q.withdrawNo()), "withdraw_no", trim(q.withdrawNo()))
                .ge(q.from() != null, timeColumn, q.from())
                .lt(q.to() != null, timeColumn, q.to())
                .orderBy(true, sortDir == SortDir.ASC, sortColumn)
                .orderBy(true, sortDir == SortDir.ASC, "id");
    }

    private static QueryWrapper<PayoutOrderEntity> payoutWrapper(long tenantId, TenantPayoutListQuery q) {
        String timeColumn = SettlementQuerySupport.resolveTimeField(
                q.timeField(), SettlementQuerySupport.PayoutField.values());
        String sortColumn = SettlementQuerySupport.resolveSortBy(
                q.sortBy(), SettlementQuerySupport.PayoutField.values());
        SortDir sortDir = SortDir.parse(q.sortDir());
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        return new QueryWrapper<PayoutOrderEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.withdrawalId() != null, "withdrawal_id", q.withdrawalId())
                .eq(q.payoutChannel() != null, "payout_channel", q.payoutChannel())
                .eq(q.status() != null, "status", q.status())
                .like(notBlank(q.payoutNo()), "payout_no", trim(q.payoutNo()))
                .like(notBlank(q.channelTradeNo()), "channel_trade_no", trim(q.channelTradeNo()))
                .ge(q.from() != null, timeColumn, q.from())
                .lt(q.to() != null, timeColumn, q.to())
                .orderBy(true, sortDir == SortDir.ASC, sortColumn)
                .orderBy(true, sortDir == SortDir.ASC, "id");
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
