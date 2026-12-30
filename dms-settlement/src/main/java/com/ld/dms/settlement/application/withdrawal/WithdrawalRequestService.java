package com.ld.dms.settlement.application.withdrawal;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.settlement.application.account.SettlementAccountLockHelper;
import com.ld.dms.settlement.application.account.SettlementAccountService;
import com.ld.dms.settlement.domain.EncodedPayeeInfo;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayeeInfoCodec;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalFeeCalculation;
import com.ld.dms.settlement.domain.WithdrawalFeeCalculator;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 提现申请、人工审批、驳回与失败终止服务。
 * 严格禁止在本服务任何事务内调用外部打款通道；两阶段非事务打款编排由后续用例在事务外完成。
 */
@Service
public class WithdrawalRequestService {

    private static final Logger log = LoggerFactory.getLogger(WithdrawalRequestService.class);

    private static final List<WithdrawalStatus> IN_PROGRESS_STATUSES = List.of(
            WithdrawalStatus.PENDING_REVIEW,
            WithdrawalStatus.APPROVED,
            WithdrawalStatus.PAYING,
            WithdrawalStatus.PAY_FAILED);

    private final SettlementAccountLockHelper accountLockHelper;
    private final SettlementAccountService accountService;
    private final SettlementAccountMapper accountMapper;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final WithdrawalRequestMapper withdrawalRequestMapper;
    private final TenantQueryFacade tenantQueryFacade;
    private final DistributorStatusFacade distributorStatusFacade;
    private final PayeeInfoCodec payeeInfoCodec;
    private final TransactionTemplate transactionTemplate;

    public WithdrawalRequestService(SettlementAccountLockHelper accountLockHelper,
                                    SettlementAccountService accountService,
                                    SettlementAccountMapper accountMapper,
                                    LedgerEntryMapper ledgerEntryMapper,
                                    WithdrawalRequestMapper withdrawalRequestMapper,
                                    TenantQueryFacade tenantQueryFacade,
                                    DistributorStatusFacade distributorStatusFacade,
                                    PayeeInfoCodec payeeInfoCodec,
                                    PlatformTransactionManager transactionManager) {
        this.accountLockHelper = Objects.requireNonNull(accountLockHelper, "accountLockHelper");
        this.accountService = Objects.requireNonNull(accountService, "accountService");
        this.accountMapper = Objects.requireNonNull(accountMapper, "accountMapper");
        this.ledgerEntryMapper = Objects.requireNonNull(ledgerEntryMapper, "ledgerEntryMapper");
        this.withdrawalRequestMapper = Objects.requireNonNull(withdrawalRequestMapper, "withdrawalRequestMapper");
        this.tenantQueryFacade = Objects.requireNonNull(tenantQueryFacade, "tenantQueryFacade");
        this.distributorStatusFacade = Objects.requireNonNull(distributorStatusFacade, "distributorStatusFacade");
        this.payeeInfoCodec = Objects.requireNonNull(payeeInfoCodec, "payeeInfoCodec");
        this.transactionTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
    }

    public WithdrawalOperationResult applyWithdrawal(ApplyWithdrawalCommand cmd) {
        if (cmd == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "提现申请命令不能为空");
        }
        assertDistributorActive(cmd.tenantId(), cmd.distributorId());
        TenantSettingSnapshot setting = tenantQueryFacade.getTenantSetting(cmd.tenantId());
        WithdrawalFeeCalculation calc = WithdrawalFeeCalculator.calculate(
                cmd.applyAmount(),
                setting.withdrawMinAmount(),
                setting.withdrawFeeRateBps(),
                setting.withdrawAutoApproveLimit());
        EncodedPayeeInfo encoded = payeeInfoCodec.validateAndEncode(cmd.payoutChannel(), cmd.payeeInfo());

        return accountLockHelper.executeWithAccountLock(cmd.tenantId(), cmd.distributorId(), () ->
                TenantContext.runInTenant(cmd.tenantId(), () -> transactionTemplate.execute(status ->
                        doApply(cmd, calc, encoded))));
    }

    private WithdrawalOperationResult doApply(ApplyWithdrawalCommand cmd, WithdrawalFeeCalculation calc,
                                              EncodedPayeeInfo encoded) {
        SettlementAccountEntity account = findAccount(cmd.tenantId(), cmd.distributorId());
        long withdrawable = account == null ? 0L : zeroIfNull(account.getWithdrawableAmount());
        if (account != null) {
            assertAccountNormal(account);
            if (zeroIfNull(account.getArrearsAmount()) > 0) {
                throw new BusinessException(ErrorCode.SETTLEMENT_HAS_ARREARS);
            }
        }
        if (withdrawable < calc.applyAmount()) {
            throw new BusinessException(ErrorCode.SETTLEMENT_INSUFFICIENT_BALANCE);
        }
        assertNoInProgressWithdrawal(cmd.tenantId(), cmd.distributorId());

        long pendingBefore = zeroIfNull(account.getPendingWithdrawAmount());
        account.setWithdrawableAmount(withdrawable - calc.applyAmount());
        account.setPendingWithdrawAmount(pendingBefore + calc.applyAmount());
        accountLockHelper.assertOptimisticUpdateSucceeded(accountMapper.updateById(account));

        WithdrawalStatus initialStatus = calc.autoApproved()
                ? WithdrawalStatus.APPROVED : WithdrawalStatus.PENDING_REVIEW;
        String withdrawNo = "WD" + IdWorker.getId();
        WithdrawalRequestEntity request = new WithdrawalRequestEntity();
        request.setTenantId(cmd.tenantId());
        request.setWithdrawNo(withdrawNo);
        request.setDistributorId(cmd.distributorId());
        request.setAccountId(account.getId());
        request.setApplyAmount(calc.applyAmount());
        request.setFeeAmount(calc.feeAmount());
        request.setActualAmount(calc.actualAmount());
        request.setPayoutChannel(cmd.payoutChannel());
        request.setPayeeInfoEncrypted(encoded.encrypted());
        request.setPayeeInfoMasked(encoded.masked());
        request.setStatus(initialStatus);
        withdrawalRequestMapper.insert(request);

        writeLedgerPair(account, cmd.tenantId(), cmd.distributorId(), "WITHDRAW_FREEZE:" + withdrawNo, withdrawNo,
                LedgerBizType.WITHDRAW_FREEZE,
                SettlementBucket.WITHDRAWABLE, -calc.applyAmount(), withdrawable,
                SettlementBucket.PENDING_WITHDRAW, calc.applyAmount(), pendingBefore);

        return toResult(request, calc.autoApproved());
    }

    public WithdrawalOperationResult approveWithdrawal(long tenantId, long withdrawalId, long reviewerId) {
        WithdrawalRequestEntity withdrawal = requireWithdrawal(tenantId, withdrawalId);
        WithdrawalOperationResult result = executeLocked(tenantId, withdrawal, () -> transactionTemplate.execute(status -> {
            WithdrawalRequestEntity current = reload(tenantId, withdrawalId);
            assertStatus(current, WithdrawalStatus.PENDING_REVIEW);
            LocalDateTime now = LocalDateTime.now();
            current.setStatus(WithdrawalStatus.APPROVED);
            current.setReviewerId(reviewerId);
            current.setReviewedAt(now);
            withdrawalRequestMapper.updateById(current);
            return toResult(current, false);
        }));
        audit(tenantId, reviewerId, "WITHDRAWAL_APPROVE", withdrawalId, result);
        return result;
    }

    public WithdrawalOperationResult rejectWithdrawal(long tenantId, long withdrawalId,
                                                      long reviewerId, String reason) {
        String normalizedReason = requireReason(reason);
        WithdrawalRequestEntity withdrawal = requireWithdrawal(tenantId, withdrawalId);
        WithdrawalOperationResult result = executeLocked(tenantId, withdrawal, () -> transactionTemplate.execute(status -> {
            WithdrawalRequestEntity current = reload(tenantId, withdrawalId);
            assertStatus(current, WithdrawalStatus.PENDING_REVIEW);
            refundWithdrawal(tenantId, current);
            current.setStatus(WithdrawalStatus.REJECTED);
            current.setReviewerId(reviewerId);
            current.setReviewedAt(LocalDateTime.now());
            current.setRejectOrTerminateReason(normalizedReason);
            withdrawalRequestMapper.updateById(current);
            return toResult(current, false);
        }));
        audit(tenantId, reviewerId, "WITHDRAWAL_REJECT", withdrawalId, result);
        return result;
    }

    public WithdrawalOperationResult terminateFailedWithdrawal(long tenantId, long withdrawalId,
                                                               long operatorId, String reason) {
        String normalizedReason = requireReason(reason);
        WithdrawalRequestEntity withdrawal = requireWithdrawal(tenantId, withdrawalId);
        WithdrawalOperationResult result = executeLocked(tenantId, withdrawal, () -> transactionTemplate.execute(status -> {
            WithdrawalRequestEntity current = reload(tenantId, withdrawalId);
            assertStatus(current, WithdrawalStatus.PAY_FAILED);
            refundWithdrawal(tenantId, current);
            current.setStatus(WithdrawalStatus.TERMINATED);
            current.setReviewerId(operatorId);
            LocalDateTime now = LocalDateTime.now();
            current.setReviewedAt(now);
            current.setTerminatedAt(now);
            current.setRejectOrTerminateReason(normalizedReason);
            withdrawalRequestMapper.updateById(current);
            return toResult(current, false);
        }));
        audit(tenantId, operatorId, "WITHDRAWAL_TERMINATE", withdrawalId, result);
        return result;
    }

    private static void audit(long tenantId, long operatorId, String action, long withdrawalId,
                              WithdrawalOperationResult result) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, "tenant", tenantId, operatorId, action, "WITHDRAWAL", String.valueOf(withdrawalId),
                "SUCCESS", null,
                "withdrawNo=" + result.withdrawNo() + ",status=" + result.status()
                        + ",applyAmount=" + result.applyAmount()));
    }

    public PayeePlaintextView getPayeePlaintext(long tenantId, long withdrawalId, long operatorId) {
        WithdrawalRequestEntity withdrawal = requireWithdrawal(tenantId, withdrawalId);
        PayeeInfo plaintext = payeeInfoCodec.decrypt(withdrawal.getPayeeInfoEncrypted());
        log.info("AUDIT payee_plaintext_viewed tenantId={} withdrawalId={} withdrawNo={} operatorId={}",
                tenantId, withdrawalId, withdrawal.getWithdrawNo(), operatorId);
        return new PayeePlaintextView(
                withdrawal.getId(),
                withdrawal.getWithdrawNo(),
                withdrawal.getPayoutChannel(),
                plaintext);
    }

    private <T> T executeLocked(long tenantId, WithdrawalRequestEntity withdrawal, Supplier<T> action) {
        return accountLockHelper.executeWithAccountLock(tenantId, withdrawal.getDistributorId(), () ->
                TenantContext.runInTenant(tenantId, action));
    }

    private void refundWithdrawal(long tenantId, WithdrawalRequestEntity current) {
        SettlementAccountEntity account = findAccount(tenantId, current.getDistributorId());
        if (account == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "结算账户不存在");
        }
        long pendingBefore = zeroIfNull(account.getPendingWithdrawAmount());
        long withdrawableBefore = zeroIfNull(account.getWithdrawableAmount());
        long amount = current.getApplyAmount();
        if (pendingBefore < amount) {
            throw new BusinessException(ErrorCode.CONFLICT, "待打款余额不足以退回");
        }
        account.setPendingWithdrawAmount(pendingBefore - amount);
        account.setWithdrawableAmount(withdrawableBefore + amount);
        accountLockHelper.assertOptimisticUpdateSucceeded(accountMapper.updateById(account));

        writeLedgerPair(account, tenantId, current.getDistributorId(),
                "WITHDRAW_REFUND:" + current.getWithdrawNo(), current.getWithdrawNo(),
                LedgerBizType.WITHDRAW_REFUND,
                SettlementBucket.PENDING_WITHDRAW, -amount, pendingBefore,
                SettlementBucket.WITHDRAWABLE, amount, withdrawableBefore);
    }

    private void writeLedgerPair(SettlementAccountEntity account, long tenantId, long distributorId,
                                 String bizKey, String bizNo, LedgerBizType bizType,
                                 SettlementBucket firstBucket, long firstDelta, long firstBefore,
                                 SettlementBucket secondBucket, long secondDelta, long secondBefore) {
        insertLedgerEntry(account, tenantId, distributorId, bizKey, bizNo, bizType,
                firstBucket, firstDelta, firstBefore);
        insertLedgerEntry(account, tenantId, distributorId, bizKey, bizNo, bizType,
                secondBucket, secondDelta, secondBefore);
    }

    private void insertLedgerEntry(SettlementAccountEntity account, long tenantId, long distributorId,
                                   String bizKey, String bizNo, LedgerBizType bizType,
                                   SettlementBucket bucket, long delta, long before) {
        LedgerEntryEntity entry = new LedgerEntryEntity();
        entry.setTenantId(tenantId);
        entry.setAccountId(account.getId());
        entry.setDistributorId(distributorId);
        entry.setIdempotencyKey(bizKey + ":" + bucket.name());
        entry.setBizType(bizType);
        entry.setBizNo(bizNo);
        entry.setBucket(bucket);
        entry.setDeltaAmount(delta);
        entry.setBalanceBefore(before);
        entry.setBalanceAfter(before + delta);
        ledgerEntryMapper.insert(entry);
    }

    private void assertDistributorActive(long tenantId, long distributorId) {
        DistributorStatus status = distributorStatusFacade.findStatus(tenantId, distributorId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在"));
        if (status != DistributorStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        }
    }

    private static void assertAccountNormal(SettlementAccountEntity account) {
        if (account.getStatus() != SettlementAccountStatus.NORMAL) {
            throw new BusinessException(ErrorCode.SETTLEMENT_ACCOUNT_FROZEN);
        }
    }

    private void assertNoInProgressWithdrawal(long tenantId, long distributorId) {
        Long count = withdrawalRequestMapper.selectCount(new LambdaQueryWrapper<WithdrawalRequestEntity>()
                .eq(WithdrawalRequestEntity::getTenantId, tenantId)
                .eq(WithdrawalRequestEntity::getDistributorId, distributorId)
                .in(WithdrawalRequestEntity::getStatus, IN_PROGRESS_STATUSES));
        if (count != null && count > 0) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_IN_PROGRESS_EXISTS);
        }
    }

    private WithdrawalRequestEntity requireWithdrawal(long tenantId, long withdrawalId) {
        return TenantContext.runInTenant(tenantId, () -> findWithdrawal(tenantId, withdrawalId));
    }

    private WithdrawalRequestEntity findWithdrawal(long tenantId, long withdrawalId) {
        WithdrawalRequestEntity withdrawal = withdrawalRequestMapper.selectOne(
                new LambdaQueryWrapper<WithdrawalRequestEntity>()
                        .eq(WithdrawalRequestEntity::getTenantId, tenantId)
                        .eq(WithdrawalRequestEntity::getId, withdrawalId));
        if (withdrawal == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "提现申请不存在");
        }
        return withdrawal;
    }

    private WithdrawalRequestEntity reload(long tenantId, long withdrawalId) {
        return findWithdrawal(tenantId, withdrawalId);
    }

    private SettlementAccountEntity findAccount(long tenantId, long distributorId) {
        return accountMapper.selectOne(new LambdaQueryWrapper<SettlementAccountEntity>()
                .eq(SettlementAccountEntity::getTenantId, tenantId)
                .eq(SettlementAccountEntity::getDistributorId, distributorId));
    }

    private static void assertStatus(WithdrawalRequestEntity current, WithdrawalStatus expected) {
        if (current.getStatus() != expected) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_STATE_INVALID);
        }
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "驳回或终止原因不能为空");
        }
        return reason.trim();
    }

    private static long zeroIfNull(Long value) {
        return value == null ? 0L : value;
    }

    private static WithdrawalOperationResult toResult(WithdrawalRequestEntity entity, boolean autoApproved) {
        return new WithdrawalOperationResult(
                entity.getId(),
                entity.getWithdrawNo(),
                entity.getStatus(),
                entity.getApplyAmount(),
                entity.getFeeAmount(),
                entity.getActualAmount(),
                autoApproved);
    }
}
