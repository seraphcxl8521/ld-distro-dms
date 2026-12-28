package com.ld.dms.settlement.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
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
        TenantAccountListQuery q = query == null
                ? new TenantAccountListQuery(null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();

        QueryWrapper<SettlementAccountEntity> wrapper = new QueryWrapper<SettlementAccountEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.status() != null, "status", q.status())
                .gt(Boolean.TRUE.equals(q.hasArrears()), "arrears_amount", 0)
                .eq(Boolean.FALSE.equals(q.hasArrears()), "arrears_amount", 0)
                .orderByDesc("updated_at")
                .orderByDesc("id");
        Page<SettlementAccountEntity> pageResult = settlementAccountMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<SettlementAccountEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<SettlementAccountView> items = rows == null ? List.of()
                : rows.stream().map(SettlementViewConverter::toAccount).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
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
        TenantLedgerListQuery q = query == null
                ? new TenantLedgerListQuery(null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        validateRange(q.from(), q.to());

        QueryWrapper<LedgerEntryEntity> wrapper = new QueryWrapper<LedgerEntryEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.bizType() != null, "biz_type", q.bizType())
                .eq(q.bucket() != null, "bucket", q.bucket())
                .like(notBlank(q.bizNo()), "biz_no", trim(q.bizNo()))
                .ge(q.from() != null, "created_at", q.from())
                .lt(q.to() != null, "created_at", q.to())
                .orderByDesc("created_at")
                .orderByDesc("id");
        Page<LedgerEntryEntity> pageResult = ledgerEntryMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<LedgerEntryEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(SettlementViewConverter.toLedgerEntries(rows),
                totalCount, page.pageNo(), page.pageSize());
    }

    public PageResult<WithdrawalSummaryView> listWithdrawals(long tenantId,
                                                             TenantWithdrawalListQuery query) {
        TenantWithdrawalListQuery q = query == null
                ? new TenantWithdrawalListQuery(null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        validateRange(q.from(), q.to());

        QueryWrapper<WithdrawalRequestEntity> wrapper = new QueryWrapper<WithdrawalRequestEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.distributorId() != null, "distributor_id", q.distributorId())
                .eq(q.status() != null, "status", q.status())
                .eq(q.payoutChannel() != null, "payout_channel", q.payoutChannel())
                .like(notBlank(q.withdrawNo()), "withdraw_no", trim(q.withdrawNo()))
                .ge(q.from() != null, "created_at", q.from())
                .lt(q.to() != null, "created_at", q.to())
                .orderByDesc("created_at")
                .orderByDesc("id");
        Page<WithdrawalRequestEntity> pageResult = withdrawalRequestMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<WithdrawalRequestEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(SettlementViewConverter.toWithdrawalSummaries(rows),
                totalCount, page.pageNo(), page.pageSize());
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

    private static void validateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围必须满足 from < to");
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
