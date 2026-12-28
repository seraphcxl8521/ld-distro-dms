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
 * 分销商端只读结算查询服务：强绑定当前分销商，只读路径不写库，越权查询一律按不存在处理。
 */
@Service
public class DistributorSettlementQueryService {

    private final SettlementAccountMapper settlementAccountMapper;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final WithdrawalRequestMapper withdrawalRequestMapper;
    private final PayoutOrderMapper payoutOrderMapper;

    public DistributorSettlementQueryService(SettlementAccountMapper settlementAccountMapper,
                                             LedgerEntryMapper ledgerEntryMapper,
                                             WithdrawalRequestMapper withdrawalRequestMapper,
                                             PayoutOrderMapper payoutOrderMapper) {
        this.settlementAccountMapper = settlementAccountMapper;
        this.ledgerEntryMapper = ledgerEntryMapper;
        this.withdrawalRequestMapper = withdrawalRequestMapper;
        this.payoutOrderMapper = payoutOrderMapper;
    }

    public SettlementAccountView getMyAccount(long tenantId, long distributorId) {
        SettlementAccountEntity account = settlementAccountMapper.selectOne(
                new QueryWrapper<SettlementAccountEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("distributor_id", distributorId));
        return account == null
                ? SettlementViewConverter.defaultAccount(tenantId, distributorId)
                : SettlementViewConverter.toAccount(account);
    }

    public PageResult<LedgerEntryView> listMyLedger(long tenantId, long distributorId,
                                                    DistributorLedgerListQuery query) {
        DistributorLedgerListQuery q = query == null
                ? new DistributorLedgerListQuery(null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        QueryWrapper<LedgerEntryEntity> wrapper = ledgerWrapper(tenantId, distributorId, q);
        Page<LedgerEntryEntity> pageResult = ledgerEntryMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<LedgerEntryEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(SettlementViewConverter.toLedgerEntries(rows),
                totalCount, page.pageNo(), page.pageSize());
    }

    public long countMyLedger(long tenantId, long distributorId, DistributorLedgerListQuery query) {
        Long total = ledgerEntryMapper.selectCount(ledgerWrapper(tenantId, distributorId, query));
        return total == null ? 0L : total;
    }

    public List<LedgerEntryView> listMyLedgerBatch(long tenantId, long distributorId,
                                                   DistributorLedgerListQuery query,
                                                   int pageNo, int batchSize) {
        SettlementQuerySupport.validateBatch(pageNo, batchSize);
        Page<LedgerEntryEntity> pageResult = ledgerEntryMapper.selectPage(
                new Page<>(pageNo, batchSize, false), ledgerWrapper(tenantId, distributorId, query));
        return SettlementViewConverter.toLedgerEntries(pageResult == null ? null : pageResult.getRecords());
    }

    public PageResult<WithdrawalSummaryView> listMyWithdrawals(long tenantId, long distributorId,
                                                                DistributorWithdrawalListQuery query) {
        DistributorWithdrawalListQuery q = query == null
                ? new DistributorWithdrawalListQuery(null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        QueryWrapper<WithdrawalRequestEntity> wrapper = withdrawalWrapper(tenantId, distributorId, q);
        Page<WithdrawalRequestEntity> pageResult = withdrawalRequestMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<WithdrawalRequestEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(SettlementViewConverter.toWithdrawalSummaries(rows),
                totalCount, page.pageNo(), page.pageSize());
    }

    public long countMyWithdrawals(long tenantId, long distributorId, DistributorWithdrawalListQuery query) {
        Long total = withdrawalRequestMapper.selectCount(withdrawalWrapper(tenantId, distributorId, query));
        return total == null ? 0L : total;
    }

    public List<WithdrawalSummaryView> listMyWithdrawalsBatch(long tenantId, long distributorId,
                                                              DistributorWithdrawalListQuery query,
                                                              int pageNo, int batchSize) {
        SettlementQuerySupport.validateBatch(pageNo, batchSize);
        Page<WithdrawalRequestEntity> pageResult = withdrawalRequestMapper.selectPage(
                new Page<>(pageNo, batchSize, false), withdrawalWrapper(tenantId, distributorId, query));
        return SettlementViewConverter.toWithdrawalSummaries(pageResult == null ? null : pageResult.getRecords());
    }

    public WithdrawalDetailView getMyWithdrawalDetail(long tenantId, long distributorId,
                                                      long withdrawalId) {
        WithdrawalRequestEntity withdrawal = withdrawalRequestMapper.selectOne(
                new QueryWrapper<WithdrawalRequestEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("distributor_id", distributorId)
                        .eq("id", withdrawalId));
        if (withdrawal == null || !Long.valueOf(distributorId).equals(withdrawal.getDistributorId())) {
            // 统一按不存在处理，避免泄露其他分销商提现单是否存在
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

    private static QueryWrapper<LedgerEntryEntity> ledgerWrapper(long tenantId, long distributorId,
                                                                 DistributorLedgerListQuery q) {
        String timeColumn = SettlementQuerySupport.resolveTimeField(
                q.timeField(), SettlementQuerySupport.LedgerField.values());
        String sortColumn = SettlementQuerySupport.resolveSortBy(
                q.sortBy(), SettlementQuerySupport.LedgerField.values());
        SortDir sortDir = SortDir.parse(q.sortDir());
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        return new QueryWrapper<LedgerEntryEntity>()
                .eq("tenant_id", tenantId)
                .eq("distributor_id", distributorId)
                .eq(q.bizType() != null, "biz_type", q.bizType())
                .eq(q.bucket() != null, "bucket", q.bucket())
                .ge(q.from() != null, timeColumn, q.from())
                .lt(q.to() != null, timeColumn, q.to())
                .orderBy(true, sortDir == SortDir.ASC, sortColumn)
                .orderBy(true, sortDir == SortDir.ASC, "id");
    }

    private static QueryWrapper<WithdrawalRequestEntity> withdrawalWrapper(long tenantId, long distributorId,
                                                                           DistributorWithdrawalListQuery q) {
        String timeColumn = SettlementQuerySupport.resolveTimeField(
                q.timeField(), SettlementQuerySupport.WithdrawalField.values());
        String sortColumn = SettlementQuerySupport.resolveSortBy(
                q.sortBy(), SettlementQuerySupport.WithdrawalField.values());
        SortDir sortDir = SortDir.parse(q.sortDir());
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        return new QueryWrapper<WithdrawalRequestEntity>()
                .eq("tenant_id", tenantId)
                .eq("distributor_id", distributorId)
                .eq(q.status() != null, "status", q.status())
                .ge(q.from() != null, timeColumn, q.from())
                .lt(q.to() != null, timeColumn, q.to())
                .orderBy(true, sortDir == SortDir.ASC, sortColumn)
                .orderBy(true, sortDir == SortDir.ASC, "id");
    }
}
