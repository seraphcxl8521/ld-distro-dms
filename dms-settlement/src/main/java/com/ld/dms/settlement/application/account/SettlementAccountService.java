package com.ld.dms.settlement.application.account;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 结算账户应用服务：写路径幂等建户、只读快照、账户止付与解冻。
 */
@Service
public class SettlementAccountService {

    private final SettlementAccountMapper accountMapper;
    private final SettlementAccountLockHelper accountLockHelper;
    private final DistributorStatusFacade distributorStatusFacade;

    public SettlementAccountService(SettlementAccountMapper accountMapper,
                                    SettlementAccountLockHelper accountLockHelper,
                                    DistributorStatusFacade distributorStatusFacade) {
        this.accountMapper = accountMapper;
        this.accountLockHelper = accountLockHelper;
        this.distributorStatusFacade = distributorStatusFacade;
    }

    public SettlementAccountEntity ensureAccountExists(long tenantId, long distributorId) {
        return TenantContext.runInTenant(tenantId, () -> {
            SettlementAccountEntity existing = findAccount(tenantId, distributorId);
            if (existing != null) {
                return existing;
            }
            SettlementAccountEntity account = newAccount(tenantId, distributorId);
            try {
                accountMapper.insert(account);
                return account;
            } catch (DuplicateKeyException e) {
                SettlementAccountEntity concurrent = findAccount(tenantId, distributorId);
                if (concurrent != null) {
                    return concurrent;
                }
                throw e;
            }
        });
    }

    public SettlementAccountSnapshot getAccountSnapshotReadOnly(long tenantId, long distributorId) {
        return TenantContext.runInTenant(tenantId, () -> {
            SettlementAccountEntity account = findAccount(tenantId, distributorId);
            return account == null
                    ? defaultSnapshot(tenantId, distributorId)
                    : toSnapshot(account);
        });
    }

    public SettlementAccountSnapshot freezeAccount(long tenantId, long distributorId, long operatorId, String reason) {
        validateReason(reason);
        if (distributorStatusFacade.findStatus(tenantId, distributorId).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
        }
        SettlementAccountSnapshot snapshot = accountLockHelper.executeWithAccountLock(tenantId, distributorId, () -> {
            SettlementAccountEntity account = ensureAccountExists(tenantId, distributorId);
            if (account.getStatus() == SettlementAccountStatus.FROZEN) {
                return toSnapshot(account);
            }
            account.setStatus(SettlementAccountStatus.FROZEN);
            int updated = TenantContext.runInTenant(tenantId, () -> accountMapper.updateById(account));
            accountLockHelper.assertOptimisticUpdateSucceeded(updated);
            return toSnapshot(account);
        });
        audit(tenantId, distributorId, operatorId, "SETTLEMENT_ACCOUNT_FREEZE", snapshot);
        return snapshot;
    }

    public SettlementAccountSnapshot unfreezeAccount(long tenantId, long distributorId, long operatorId, String reason) {
        validateReason(reason);
        SettlementAccountSnapshot snapshot = accountLockHelper.executeWithAccountLock(tenantId, distributorId, () -> {
            SettlementAccountEntity account = TenantContext.runInTenant(tenantId, () -> findAccount(tenantId, distributorId));
            if (account == null) {
                return defaultSnapshot(tenantId, distributorId);
            }
            if (account.getStatus() == SettlementAccountStatus.NORMAL) {
                return toSnapshot(account);
            }
            account.setStatus(SettlementAccountStatus.NORMAL);
            int updated = TenantContext.runInTenant(tenantId, () -> accountMapper.updateById(account));
            accountLockHelper.assertOptimisticUpdateSucceeded(updated);
            return toSnapshot(account);
        });
        audit(tenantId, distributorId, operatorId, "SETTLEMENT_ACCOUNT_UNFREEZE", snapshot);
        return snapshot;
    }

    private static void audit(long tenantId, long distributorId, long operatorId,
                              String action, SettlementAccountSnapshot snapshot) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, "tenant", tenantId, operatorId, action, "SETTLEMENT_ACCOUNT",
                String.valueOf(distributorId), "SUCCESS", null,
                "status=" + snapshot.status()));
    }

    private void validateReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "账户止付/解冻原因不能为空");
        }
    }

    private SettlementAccountEntity findAccount(long tenantId, long distributorId) {
        return accountMapper.selectOne(new LambdaQueryWrapper<SettlementAccountEntity>()
                .eq(SettlementAccountEntity::getTenantId, tenantId)
                .eq(SettlementAccountEntity::getDistributorId, distributorId));
    }

    private SettlementAccountEntity newAccount(long tenantId, long distributorId) {
        SettlementAccountEntity account = new SettlementAccountEntity();
        account.setTenantId(tenantId);
        account.setDistributorId(distributorId);
        account.setFrozenAmount(0L);
        account.setWithdrawableAmount(0L);
        account.setPendingWithdrawAmount(0L);
        account.setArrearsAmount(0L);
        account.setVersion(0);
        account.setStatus(SettlementAccountStatus.NORMAL);
        return account;
    }

    private static SettlementAccountSnapshot defaultSnapshot(long tenantId, long distributorId) {
        return new SettlementAccountSnapshot(tenantId, distributorId, 0L, 0L, 0L, 0L,
                SettlementAccountStatus.NORMAL.name());
    }

    private static SettlementAccountSnapshot toSnapshot(SettlementAccountEntity account) {
        return new SettlementAccountSnapshot(
                account.getTenantId(),
                account.getDistributorId(),
                account.getFrozenAmount(),
                account.getWithdrawableAmount(),
                account.getPendingWithdrawAmount(),
                account.getArrearsAmount(),
                account.getStatus().name());
    }
}
