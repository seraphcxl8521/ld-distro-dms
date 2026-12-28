package com.ld.dms.settlement.application.ledger;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * 四桶结算账本核心引擎：账户锁 + 事务内逐桶流水与账户乐观锁更新 + 业务事件幂等。
 * 所有资金变动入口都收口到 {@link #applyDeltas} 及其内部锁/事务骨架，供核销、提现等用例复用。
 */
@Service
public class SettlementLedgerService {

    static final String ACCOUNT_LOCK_KEY_PREFIX = "dms:settlement:acct-lock:";
    private static final long LOCK_WAIT_SECONDS = 2L;
    private static final long LOCK_LEASE_SECONDS = 10L;

    private final SettlementAccountMapper accountMapper;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final RedissonClient redissonClient;
    private final TransactionTemplate transactionTemplate;

    public SettlementLedgerService(SettlementAccountMapper accountMapper,
                                   LedgerEntryMapper ledgerEntryMapper,
                                   RedissonClient redissonClient,
                                   PlatformTransactionManager transactionManager) {
        this.accountMapper = accountMapper;
        this.ledgerEntryMapper = ledgerEntryMapper;
        this.redissonClient = redissonClient;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 通用账本变更入口：在账户分布式锁与单事务内完成幂等建户、幂等检查、逐桶流水与账户乐观锁更新。
     */
    public LedgerMutationResult applyDeltas(long tenantId, long distributorId, String bizKey, String bizNo,
                                            List<LedgerBucketDelta> deltas) {
        validateDeltas(deltas);
        return mutate(tenantId, distributorId, bizKey, bizNo, account -> deltas);
    }

    public LedgerMutationResult freezeCommission(long tenantId, long distributorId, String bizKey, String bizNo,
                                                 long amountCents) {
        requirePositiveAmount(amountCents);
        return mutate(tenantId, distributorId, bizKey, bizNo, account ->
                List.of(new LedgerBucketDelta(SettlementBucket.FROZEN, LedgerBizType.COMM_FREEZE, amountCents)));
    }

    public LedgerMutationResult settleCommission(long tenantId, long distributorId, String bizKey, String bizNo,
                                                 long amountCents) {
        requirePositiveAmount(amountCents);
        return mutate(tenantId, distributorId, bizKey, bizNo, account -> {
            if (balanceOf(account, SettlementBucket.FROZEN) < amountCents) {
                throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "冻结余额不足，无法结算");
            }
            long offset = Math.min(balanceOf(account, SettlementBucket.ARREARS), amountCents);
            long toWithdrawable = amountCents - offset;
            List<LedgerBucketDelta> deltas = new ArrayList<>();
            deltas.add(new LedgerBucketDelta(SettlementBucket.FROZEN, LedgerBizType.COMM_SETTLE, -amountCents));
            if (offset > 0) {
                deltas.add(new LedgerBucketDelta(SettlementBucket.ARREARS, LedgerBizType.ARREARS_OFFSET, -offset));
            }
            if (toWithdrawable > 0) {
                deltas.add(new LedgerBucketDelta(SettlementBucket.WITHDRAWABLE, LedgerBizType.COMM_SETTLE, toWithdrawable));
            }
            return deltas;
        });
    }

    public LedgerMutationResult reverseFrozenCommission(long tenantId, long distributorId, String bizKey, String bizNo,
                                                        long amountCents) {
        requirePositiveAmount(amountCents);
        return mutate(tenantId, distributorId, bizKey, bizNo, account -> {
            if (balanceOf(account, SettlementBucket.FROZEN) < amountCents) {
                throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "冻结余额不足，无法逆向扣减");
            }
            return List.of(new LedgerBucketDelta(SettlementBucket.FROZEN, LedgerBizType.REV_DEDUCT_FROZEN, -amountCents));
        });
    }

    /**
     * 已结算分润逆向冲正：只扣 WITHDRAWABLE，不足部分转 ARREARS，严禁触碰 FROZEN。
     */
    public LedgerMutationResult reverseSettledCommission(long tenantId, long distributorId, String bizKey, String bizNo,
                                                         long amountCents) {
        requirePositiveAmount(amountCents);
        return mutate(tenantId, distributorId, bizKey, bizNo, account -> {
            long deductWithdrawable = Math.min(balanceOf(account, SettlementBucket.WITHDRAWABLE), amountCents);
            long toArrears = amountCents - deductWithdrawable;
            List<LedgerBucketDelta> deltas = new ArrayList<>();
            if (deductWithdrawable > 0) {
                deltas.add(new LedgerBucketDelta(SettlementBucket.WITHDRAWABLE,
                        LedgerBizType.REV_DEDUCT_WITHDRAWABLE, -deductWithdrawable));
            }
            if (toArrears > 0) {
                deltas.add(new LedgerBucketDelta(SettlementBucket.ARREARS, LedgerBizType.REV_TO_ARREARS, toArrears));
            }
            return deltas;
        });
    }

    private LedgerMutationResult mutate(long tenantId, long distributorId, String bizKey, String bizNo,
                                        Function<SettlementAccountEntity, List<LedgerBucketDelta>> planner) {
        requirePositiveId(tenantId, "tenantId");
        requirePositiveId(distributorId, "distributorId");
        requireText(bizKey, "bizKey");
        requireText(bizNo, "bizNo");
        return TenantContext.runInTenant(tenantId, () -> {
            RLock lock = redissonClient.getLock(ACCOUNT_LOCK_KEY_PREFIX + tenantId + ":" + distributorId);
            boolean acquired;
            try {
                acquired = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ErrorCode.CONFLICT, "结算账户锁获取被中断");
            }
            if (!acquired) {
                throw new BusinessException(ErrorCode.CONFLICT, "结算账户正在并发变更，请稍后重试");
            }
            try {
                try {
                    return transactionTemplate.execute(status -> doMutate(tenantId, distributorId, bizKey, bizNo, planner));
                } catch (DuplicateKeyException e) {
                    SettlementAccountEntity account = ensureAccount(tenantId, distributorId);
                    return new LedgerMutationResult(true, toSnapshot(account), List.of());
                }
            } finally {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
        });
    }

    private LedgerMutationResult doMutate(long tenantId, long distributorId, String bizKey, String bizNo,
                                          Function<SettlementAccountEntity, List<LedgerBucketDelta>> planner) {
        SettlementAccountEntity account = ensureAccount(tenantId, distributorId);
        if (hasExistingEntry(tenantId, bizKey)) {
            return new LedgerMutationResult(true, toSnapshot(account), List.of());
        }
        List<LedgerBucketDelta> deltas = planner.apply(account);
        validateDeltas(deltas);

        Map<SettlementBucket, Long> balances = new EnumMap<>(SettlementBucket.class);
        for (SettlementBucket bucket : SettlementBucket.values()) {
            balances.put(bucket, balanceOf(account, bucket));
        }
        List<LedgerEntryEntity> entries = new ArrayList<>(deltas.size());
        for (LedgerBucketDelta delta : deltas) {
            long before = balances.get(delta.bucket());
            long after = before + delta.deltaAmount();
            if (after < 0) {
                throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY,
                        "资金桶余额不足: " + delta.bucket().name());
            }
            LedgerEntryEntity entry = new LedgerEntryEntity();
            entry.setTenantId(tenantId);
            entry.setAccountId(account.getId());
            entry.setDistributorId(distributorId);
            entry.setIdempotencyKey(bizKey + ":" + delta.bucket().name());
            entry.setBizType(delta.bizType());
            entry.setBizNo(bizNo);
            entry.setBucket(delta.bucket());
            entry.setDeltaAmount(delta.deltaAmount());
            entry.setBalanceBefore(before);
            entry.setBalanceAfter(after);
            ledgerEntryMapper.insert(entry);
            entries.add(entry);
            balances.put(delta.bucket(), after);
        }

        account.setFrozenAmount(balances.get(SettlementBucket.FROZEN));
        account.setWithdrawableAmount(balances.get(SettlementBucket.WITHDRAWABLE));
        account.setPendingWithdrawAmount(balances.get(SettlementBucket.PENDING_WITHDRAW));
        account.setArrearsAmount(balances.get(SettlementBucket.ARREARS));
        if (accountMapper.updateById(account) == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "结算账户并发更新冲突，请稍后重试");
        }
        return new LedgerMutationResult(false, toSnapshot(account), entries);
    }

    private SettlementAccountEntity ensureAccount(long tenantId, long distributorId) {
        SettlementAccountEntity account = findAccount(tenantId, distributorId);
        if (account != null) {
            return account;
        }
        SettlementAccountEntity created = new SettlementAccountEntity();
        created.setTenantId(tenantId);
        created.setDistributorId(distributorId);
        created.setFrozenAmount(0L);
        created.setWithdrawableAmount(0L);
        created.setPendingWithdrawAmount(0L);
        created.setArrearsAmount(0L);
        created.setVersion(0);
        created.setStatus(SettlementAccountStatus.NORMAL);
        try {
            accountMapper.insert(created);
            return created;
        } catch (DuplicateKeyException e) {
            SettlementAccountEntity concurrent = findAccount(tenantId, distributorId);
            if (concurrent == null) {
                throw new BusinessException(ErrorCode.CONFLICT, "结算账户并发创建冲突");
            }
            return concurrent;
        }
    }

    private SettlementAccountEntity findAccount(long tenantId, long distributorId) {
        return accountMapper.selectOne(new LambdaQueryWrapper<SettlementAccountEntity>()
                .eq(SettlementAccountEntity::getTenantId, tenantId)
                .eq(SettlementAccountEntity::getDistributorId, distributorId));
    }

    private boolean hasExistingEntry(long tenantId, String bizKey) {
        List<String> keys = Arrays.stream(SettlementBucket.values())
                .map(bucket -> bizKey + ":" + bucket.name())
                .toList();
        Long count = ledgerEntryMapper.selectCount(new LambdaQueryWrapper<LedgerEntryEntity>()
                .eq(LedgerEntryEntity::getTenantId, tenantId)
                .in(LedgerEntryEntity::getIdempotencyKey, keys));
        return count != null && count > 0;
    }

    private static void validateDeltas(List<LedgerBucketDelta> deltas) {
        if (deltas == null || deltas.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "账本变动列表不能为空");
        }
        Set<SettlementBucket> buckets = new HashSet<>();
        for (LedgerBucketDelta delta : deltas) {
            if (delta == null || delta.bucket() == null || delta.bizType() == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "账本变动缺少资金桶或业务类型");
            }
            if (delta.deltaAmount() == 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "账本变动金额不能为 0");
            }
            if (!buckets.add(delta.bucket())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "同一资金桶在同一次变动中只能出现一次");
            }
        }
    }

    private static void requirePositiveAmount(long amountCents) {
        if (amountCents <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "金额必须大于 0");
        }
    }

    private static void requirePositiveId(long value, String name) {
        if (value <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, name + " 必须大于 0");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, name + " 不能为空");
        }
    }

    private static long balanceOf(SettlementAccountEntity account, SettlementBucket bucket) {
        Long value = switch (bucket) {
            case FROZEN -> account.getFrozenAmount();
            case WITHDRAWABLE -> account.getWithdrawableAmount();
            case PENDING_WITHDRAW -> account.getPendingWithdrawAmount();
            case ARREARS -> account.getArrearsAmount();
        };
        return value == null ? 0L : value;
    }

    private static SettlementAccountSnapshot toSnapshot(SettlementAccountEntity account) {
        return new SettlementAccountSnapshot(
                account.getTenantId(),
                account.getDistributorId(),
                balanceOf(account, SettlementBucket.FROZEN),
                balanceOf(account, SettlementBucket.WITHDRAWABLE),
                balanceOf(account, SettlementBucket.PENDING_WITHDRAW),
                balanceOf(account, SettlementBucket.ARREARS),
                account.getStatus() == null ? SettlementAccountStatus.NORMAL.name() : account.getStatus().name());
    }
}
