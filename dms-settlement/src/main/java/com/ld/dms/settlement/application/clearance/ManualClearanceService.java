package com.ld.dms.settlement.application.clearance;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.application.account.SettlementAccountLockHelper;
import com.ld.dms.settlement.application.account.SettlementAccountService;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 人工核销：在账户锁与单事务内将 frozen / withdrawable / arrears 非零桶逐桶记账归零。
 */
@Service
public class ManualClearanceService {

    private static final Logger log = LoggerFactory.getLogger(ManualClearanceService.class);

    private final SettlementAccountLockHelper accountLockHelper;
    private final DistributorStatusFacade distributorStatusFacade;
    private final SettlementAccountService settlementAccountService;
    private final SettlementAccountMapper accountMapper;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final TransactionTemplate transactionTemplate;

    public ManualClearanceService(SettlementAccountLockHelper accountLockHelper,
                                  DistributorStatusFacade distributorStatusFacade,
                                  SettlementAccountService settlementAccountService,
                                  SettlementAccountMapper accountMapper,
                                  LedgerEntryMapper ledgerEntryMapper,
                                  PlatformTransactionManager transactionManager) {
        this.accountLockHelper = accountLockHelper;
        this.distributorStatusFacade = distributorStatusFacade;
        this.settlementAccountService = settlementAccountService;
        this.accountMapper = accountMapper;
        this.ledgerEntryMapper = ledgerEntryMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public ManualClearanceResult clearAccount(long tenantId, long distributorId, long operatorId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "人工核销原因不能为空");
        }
        if (distributorStatusFacade.findStatus(tenantId, distributorId).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
        }
        ManualClearanceResult result = accountLockHelper.executeWithAccountLock(tenantId, distributorId, () ->
                TenantContext.runInTenant(tenantId, () -> transactionTemplate.execute(status ->
                        doClearAccount(tenantId, distributorId, operatorId))));
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, "tenant", tenantId, operatorId, "SETTLEMENT_ACCOUNT_MANUAL_CLEARANCE",
                "SETTLEMENT_ACCOUNT", String.valueOf(distributorId), "SUCCESS", null,
                "clearedFrozenAmount=" + result.clearedFrozenAmount()
                        + ",clearedWithdrawableAmount=" + result.clearedWithdrawableAmount()
                        + ",clearedArrearsAmount=" + result.clearedArrearsAmount()));
        return result;
    }

    private ManualClearanceResult doClearAccount(long tenantId, long distributorId, long operatorId) {
        SettlementAccountEntity account = settlementAccountService.ensureAccountExists(tenantId, distributorId);
        long frozen = valueOrZero(account.getFrozenAmount());
        long withdrawable = valueOrZero(account.getWithdrawableAmount());
        long pendingWithdraw = valueOrZero(account.getPendingWithdrawAmount());
        long arrears = valueOrZero(account.getArrearsAmount());

        if (frozen == 0 && withdrawable == 0 && arrears == 0) {
            return new ManualClearanceResult(tenantId, distributorId, 0L, 0L, 0L, toSnapshot(account));
        }
        if (pendingWithdraw > 0) {
            throw new BusinessException(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED,
                    "账户存在打款在途金额，禁止人工核销");
        }

        String bizNo = "CLR" + IdWorker.getId();
        String bizKey = "MANUAL_CLEARANCE:" + bizNo;
        if (frozen > 0) {
            insertEntry(account, bizKey, bizNo, SettlementBucket.FROZEN, -frozen, frozen);
            account.setFrozenAmount(0L);
        }
        if (withdrawable > 0) {
            insertEntry(account, bizKey, bizNo, SettlementBucket.WITHDRAWABLE, -withdrawable, withdrawable);
            account.setWithdrawableAmount(0L);
        }
        if (arrears > 0) {
            insertEntry(account, bizKey, bizNo, SettlementBucket.ARREARS, -arrears, arrears);
            account.setArrearsAmount(0L);
        }
        accountLockHelper.assertOptimisticUpdateSucceeded(accountMapper.updateById(account));

        log.info("Manual clearance completed tenantId={} distributorId={} operatorId={} "
                        + "clearedFrozenAmount={} clearedWithdrawableAmount={} clearedArrearsAmount={}",
                tenantId, distributorId, operatorId, frozen, withdrawable, arrears);
        return new ManualClearanceResult(tenantId, distributorId, frozen, withdrawable, arrears,
                toSnapshot(account));
    }

    private void insertEntry(SettlementAccountEntity account, String bizKey, String bizNo,
                             SettlementBucket bucket, long deltaAmount, long balanceBefore) {
        LedgerEntryEntity entry = new LedgerEntryEntity();
        entry.setTenantId(account.getTenantId());
        entry.setAccountId(account.getId());
        entry.setDistributorId(account.getDistributorId());
        entry.setIdempotencyKey(bizKey + ":" + bucket.name());
        entry.setBizType(LedgerBizType.MANUAL_CLEARANCE);
        entry.setBizNo(bizNo);
        entry.setBucket(bucket);
        entry.setDeltaAmount(deltaAmount);
        entry.setBalanceBefore(balanceBefore);
        entry.setBalanceAfter(balanceBefore + deltaAmount);
        ledgerEntryMapper.insert(entry);
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }

    private static SettlementAccountSnapshot toSnapshot(SettlementAccountEntity account) {
        return new SettlementAccountSnapshot(
                account.getTenantId(),
                account.getDistributorId(),
                valueOrZero(account.getFrozenAmount()),
                valueOrZero(account.getWithdrawableAmount()),
                valueOrZero(account.getPendingWithdrawAmount()),
                valueOrZero(account.getArrearsAmount()),
                account.getStatus() == null ? "NORMAL" : account.getStatus().name());
    }
}
