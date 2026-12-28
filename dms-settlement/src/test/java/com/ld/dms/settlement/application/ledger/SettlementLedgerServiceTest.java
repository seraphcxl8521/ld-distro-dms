package com.ld.dms.settlement.application.ledger;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SettlementLedgerServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long DISTRIBUTOR_ID = 55L;
    private static final String BIZ_KEY = "COMM:ORDER:1001";
    private static final String BIZ_NO = "ORD-1001";

    private Harness harness;
    private RLock lock;
    private RedissonClient redissonClient;
    private SettlementAccountMapper accountMapper;
    private LedgerEntryMapper ledgerEntryMapper;
    private SettlementLedgerService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SettlementAccountEntity.class);
        TableInfoHelper.initTableInfo(assistant, LedgerEntryEntity.class);
    }

    @BeforeEach
    void setUp() throws Exception {
        TenantContext.clear();
        harness = new Harness();
        accountMapper = mock(SettlementAccountMapper.class);
        ledgerEntryMapper = mock(LedgerEntryMapper.class);
        redissonClient = mock(RedissonClient.class);
        lock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), any())).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        when(accountMapper.selectOne(any())).thenAnswer(invocation -> harness.selectAccount());
        when(accountMapper.insert(any(SettlementAccountEntity.class))).thenAnswer(invocation -> {
            SettlementAccountEntity entity = invocation.getArgument(0);
            return harness.insertAccount(entity);
        });
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenAnswer(invocation -> {
            SettlementAccountEntity entity = invocation.getArgument(0);
            return harness.updateAccount(entity);
        });
        when(ledgerEntryMapper.selectCount(any())).thenAnswer(invocation -> {
            AbstractWrapper<?, ?, ?> wrapper = invocation.getArgument(0);
            return harness.countMatchingKeys(wrapper);
        });
        when(ledgerEntryMapper.insert(any(LedgerEntryEntity.class))).thenAnswer(invocation -> {
            LedgerEntryEntity entity = invocation.getArgument(0);
            return harness.insertEntry(entity);
        });

        service = new SettlementLedgerService(accountMapper, ledgerEntryMapper, redissonClient, new FakeTxManager(harness));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void freezeCommissionCreatesAccountAndWritesSingleEntry() {
        LedgerMutationResult result = service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 1000L);

        assertThat(result.duplicate()).isFalse();
        assertThat(result.entries()).hasSize(1);
        assertThat(result.accountSnapshot().frozenAmount()).isEqualTo(1000L);
        assertThat(result.accountSnapshot().status()).isEqualTo(SettlementAccountStatus.NORMAL.name());
        LedgerEntryEntity entry = result.entries().get(0);
        assertThat(entry.getBizType()).isEqualTo(LedgerBizType.COMM_FREEZE);
        assertThat(entry.getBucket()).isEqualTo(SettlementBucket.FROZEN);
        assertThat(entry.getDeltaAmount()).isEqualTo(1000L);
        assertThat(entry.getBalanceBefore()).isEqualTo(0L);
        assertThat(entry.getBalanceAfter()).isEqualTo(1000L);
        assertThat(entry.getIdempotencyKey()).isEqualTo(BIZ_KEY + ":FROZEN");
        assertThat(entry.getBizNo()).isEqualTo(BIZ_NO);
        assertThat(entry.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(entry.getDistributorId()).isEqualTo(DISTRIBUTOR_ID);

        verify(redissonClient).getLock("dms:settlement:acct-lock:7:55");
        verify(lock).unlock();
        assertThat(TenantContext.getTenantId()).isNull();
        assertLedgerInvariant();
    }

    @Test
    void settleWithoutArrearsMovesFrozenToWithdrawable() {
        harness.seedAccount(1000L, 0L, 0L, 0L);

        LedgerMutationResult result = service.settleCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 600L);

        assertThat(result.duplicate()).isFalse();
        assertThat(result.entries()).hasSize(2);
        assertDelta(result.entries().get(0), LedgerBizType.COMM_SETTLE, SettlementBucket.FROZEN, -600L, 1000L, 400L);
        assertDelta(result.entries().get(1), LedgerBizType.COMM_SETTLE, SettlementBucket.WITHDRAWABLE, 600L, 0L, 600L);
        assertBalances(result, 400L, 600L, 0L, 0L);
        assertLedgerInvariant();
    }

    @Test
    void settlePartiallyOffsetsArrearsBeforeCreditingWithdrawable() {
        harness.seedAccount(1000L, 50L, 0L, 300L);

        LedgerMutationResult result = service.settleCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 500L);

        assertThat(result.entries()).hasSize(3);
        assertDelta(result.entries().get(0), LedgerBizType.COMM_SETTLE, SettlementBucket.FROZEN, -500L, 1000L, 500L);
        assertDelta(result.entries().get(1), LedgerBizType.ARREARS_OFFSET, SettlementBucket.ARREARS, -300L, 300L, 0L);
        assertDelta(result.entries().get(2), LedgerBizType.COMM_SETTLE, SettlementBucket.WITHDRAWABLE, 200L, 50L, 250L);
        assertBalances(result, 500L, 250L, 0L, 0L);
        assertLedgerInvariant();
    }

    @Test
    void settleFullyOffsetsArrearsWithoutCreditingWithdrawable() {
        harness.seedAccount(1000L, 80L, 0L, 2000L);

        LedgerMutationResult result = service.settleCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 500L);

        assertThat(result.entries()).hasSize(2);
        assertDelta(result.entries().get(0), LedgerBizType.COMM_SETTLE, SettlementBucket.FROZEN, -500L, 1000L, 500L);
        assertDelta(result.entries().get(1), LedgerBizType.ARREARS_OFFSET, SettlementBucket.ARREARS, -500L, 2000L, 1500L);
        assertThat(result.entries()).noneMatch(e -> e.getBucket() == SettlementBucket.WITHDRAWABLE);
        assertBalances(result, 500L, 80L, 0L, 1500L);
        assertLedgerInvariant();
    }

    @Test
    void settleWithInsufficientFrozenThrows422() {
        harness.seedAccount(100L, 0L, 0L, 0L);

        assertBusinessError(() -> service.settleCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 500L),
                ErrorCode.UNPROCESSABLE_ENTITY);

        assertThat(harness.ledgerEntryCount()).isZero();
        assertBalances(harness.storedAccount, 100L, 0L, 0L, 0L);
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        verify(lock).unlock();
        assertLedgerInvariant();
    }

    @Test
    void reverseFrozenCommissionDeductsFrozen() {
        harness.seedAccount(800L, 200L, 0L, 0L);

        LedgerMutationResult result = service.reverseFrozenCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 300L);

        assertThat(result.entries()).hasSize(1);
        assertDelta(result.entries().get(0), LedgerBizType.REV_DEDUCT_FROZEN, SettlementBucket.FROZEN, -300L, 800L, 500L);
        assertBalances(result, 500L, 200L, 0L, 0L);
        assertLedgerInvariant();
    }

    @Test
    void reverseFrozenWithInsufficientFrozenThrows422() {
        harness.seedAccount(100L, 200L, 0L, 0L);

        assertBusinessError(() -> service.reverseFrozenCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 300L),
                ErrorCode.UNPROCESSABLE_ENTITY);

        assertThat(harness.ledgerEntryCount()).isZero();
        assertBalances(harness.storedAccount, 100L, 200L, 0L, 0L);
        assertLedgerInvariant();
    }

    @Test
    void reverseSettledDeductsWithdrawableFirst() {
        harness.seedAccount(500L, 1000L, 0L, 0L);

        LedgerMutationResult result = service.reverseSettledCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 400L);

        assertThat(result.entries()).hasSize(1);
        assertDelta(result.entries().get(0), LedgerBizType.REV_DEDUCT_WITHDRAWABLE, SettlementBucket.WITHDRAWABLE,
                -400L, 1000L, 600L);
        assertBalances(result, 500L, 600L, 0L, 0L);
        assertLedgerInvariant();
    }

    @Test
    void reverseSettledDeductsWithdrawableAndMovesRemainderToArrearsWithoutTouchingFrozen() {
        harness.seedAccount(777L, 300L, 0L, 50L);

        LedgerMutationResult result = service.reverseSettledCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 500L);

        assertThat(result.entries()).hasSize(2);
        assertDelta(result.entries().get(0), LedgerBizType.REV_DEDUCT_WITHDRAWABLE, SettlementBucket.WITHDRAWABLE,
                -300L, 300L, 0L);
        assertDelta(result.entries().get(1), LedgerBizType.REV_TO_ARREARS, SettlementBucket.ARREARS, 200L, 50L, 250L);
        assertThat(result.entries()).noneMatch(e -> e.getBucket() == SettlementBucket.FROZEN);
        assertBalances(result, 777L, 0L, 0L, 250L);
        assertThat(result.accountSnapshot().frozenAmount()).isEqualTo(777L);
        assertThat(harness.storedAccount.getFrozenAmount()).isEqualTo(777L);
        assertLedgerInvariant();
    }

    @Test
    void reverseSettledWithZeroWithdrawableMovesAllToArrears() {
        harness.seedAccount(900L, 0L, 0L, 0L);

        LedgerMutationResult result = service.reverseSettledCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 400L);

        assertThat(result.entries()).hasSize(1);
        assertDelta(result.entries().get(0), LedgerBizType.REV_TO_ARREARS, SettlementBucket.ARREARS, 400L, 0L, 400L);
        assertThat(result.entries()).noneMatch(e -> e.getBucket() == SettlementBucket.WITHDRAWABLE);
        assertBalances(result, 900L, 0L, 0L, 400L);
        assertLedgerInvariant();
    }

    @Test
    void duplicateBizKeyIsIdempotentAndDoesNotDoubleBook() {
        LedgerMutationResult first = service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 1000L);
        LedgerMutationResult duplicate = service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 1000L);

        assertThat(first.duplicate()).isFalse();
        assertThat(duplicate.duplicate()).isTrue();
        assertThat(duplicate.entries()).isEmpty();
        assertThat(duplicate.accountSnapshot().frozenAmount()).isEqualTo(1000L);
        assertThat(harness.ledgerEntryCount()).isEqualTo(1);
        assertBalances(harness.storedAccount, 1000L, 0L, 0L, 0L);
        assertLedgerInvariant();
    }

    @Test
    void insertDuplicateKeyExceptionIsTreatedAsIdempotentReplay() {
        harness.seedAccount(1000L, 0L, 0L, 0L);
        when(ledgerEntryMapper.insert(any(LedgerEntryEntity.class))).thenThrow(new DuplicateKeyException("dup"));

        LedgerMutationResult result = service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 500L);

        assertThat(result.duplicate()).isTrue();
        assertThat(result.entries()).isEmpty();
        assertThat(result.accountSnapshot().frozenAmount()).isEqualTo(1000L);
        assertThat(harness.ledgerEntryCount()).isZero();
        assertBalances(harness.storedAccount, 1000L, 0L, 0L, 0L);
        assertLedgerInvariant();
    }

    @Test
    void nonPositiveAmountThrows400ForAllEntryPoints() {
        harness.seedAccount(1000L, 1000L, 0L, 0L);

        List<Runnable> calls = List.of(
                () -> service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 0L),
                () -> service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, -1L),
                () -> service.settleCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 0L),
                () -> service.settleCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, -1L),
                () -> service.reverseFrozenCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 0L),
                () -> service.reverseFrozenCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, -1L),
                () -> service.reverseSettledCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 0L),
                () -> service.reverseSettledCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, -1L));

        for (Runnable call : calls) {
            assertBusinessError(call, ErrorCode.BAD_REQUEST);
        }
        verify(redissonClient, never()).getLock(anyString());
        verify(accountMapper, never()).selectOne(any());
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        assertLedgerInvariant();
    }

    @Test
    void optimisticLockZeroRowUpdateThrows409AndRollsBack() {
        harness.seedAccount(1000L, 0L, 0L, 0L);
        harness.rejectUpdate = true;

        assertBusinessError(() -> service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 500L),
                ErrorCode.CONFLICT);

        assertThat(harness.ledgerEntryCount()).isZero();
        assertBalances(harness.storedAccount, 1000L, 0L, 0L, 0L);
        verify(lock).unlock();
        assertLedgerInvariant();
    }

    @Test
    void lockAcquireFailureThrows409WithoutTouchingDatabase() throws Exception {
        when(lock.tryLock(anyLong(), anyLong(), any())).thenReturn(false);

        assertBusinessError(() -> service.freezeCommission(TENANT_ID, DISTRIBUTOR_ID, BIZ_KEY, BIZ_NO, 500L),
                ErrorCode.CONFLICT);

        verify(accountMapper, never()).selectOne(any());
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        verify(lock, never()).unlock();
        assertLedgerInvariant();
    }

    private static void assertDelta(LedgerEntryEntity entry, LedgerBizType bizType, SettlementBucket bucket,
                                    long delta, long before, long after) {
        assertThat(entry.getBizType()).isEqualTo(bizType);
        assertThat(entry.getBucket()).isEqualTo(bucket);
        assertThat(entry.getDeltaAmount()).isEqualTo(delta);
        assertThat(entry.getBalanceBefore()).isEqualTo(before);
        assertThat(entry.getBalanceAfter()).isEqualTo(after);
        assertThat(entry.getBalanceBefore() + entry.getDeltaAmount()).isEqualTo(entry.getBalanceAfter());
    }

    private static void assertBalances(LedgerMutationResult result, long frozen, long withdrawable,
                                       long pending, long arrears) {
        assertThat(result.accountSnapshot().frozenAmount()).isEqualTo(frozen);
        assertThat(result.accountSnapshot().withdrawableAmount()).isEqualTo(withdrawable);
        assertThat(result.accountSnapshot().pendingWithdrawAmount()).isEqualTo(pending);
        assertThat(result.accountSnapshot().arrearsAmount()).isEqualTo(arrears);
    }

    private static void assertBalances(SettlementAccountEntity account, long frozen, long withdrawable,
                                       long pending, long arrears) {
        assertThat(account.getFrozenAmount()).isEqualTo(frozen);
        assertThat(account.getWithdrawableAmount()).isEqualTo(withdrawable);
        assertThat(account.getPendingWithdrawAmount()).isEqualTo(pending);
        assertThat(account.getArrearsAmount()).isEqualTo(arrears);
    }

    private static void assertBusinessError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }

    private void assertLedgerInvariant() {
        Map<SettlementBucket, Long> sums = new EnumMap<>(SettlementBucket.class);
        Map<SettlementBucket, Long> lastAfter = new EnumMap<>(SettlementBucket.class);
        for (LedgerEntryEntity entry : harness.entries) {
            assertThat(entry.getBalanceBefore() + entry.getDeltaAmount()).isEqualTo(entry.getBalanceAfter());
            assertThat(entry.getBalanceAfter()).isGreaterThanOrEqualTo(0L);
            Long previousAfter = lastAfter.put(entry.getBucket(), entry.getBalanceAfter());
            if (previousAfter != null) {
                assertThat(entry.getBalanceBefore()).isEqualTo(previousAfter);
            }
            sums.merge(entry.getBucket(), entry.getDeltaAmount(), Long::sum);
        }
        SettlementAccountEntity account = harness.storedAccount;
        for (SettlementBucket bucket : SettlementBucket.values()) {
            long balance = balanceOf(account, bucket);
            assertThat(balance).isGreaterThanOrEqualTo(0L);
            assertThat(sums.getOrDefault(bucket, 0L)).as("ledger sum for %s", bucket).isEqualTo(balance);
        }
    }

    private static long balanceOf(SettlementAccountEntity account, SettlementBucket bucket) {
        if (account == null) {
            return 0L;
        }
        return switch (bucket) {
            case FROZEN -> account.getFrozenAmount();
            case WITHDRAWABLE -> account.getWithdrawableAmount();
            case PENDING_WITHDRAW -> account.getPendingWithdrawAmount();
            case ARREARS -> account.getArrearsAmount();
        };
    }

    private static SettlementAccountEntity copyAccount(SettlementAccountEntity source) {
        if (source == null) {
            return null;
        }
        SettlementAccountEntity copy = new SettlementAccountEntity();
        copy.setId(source.getId());
        copy.setTenantId(source.getTenantId());
        copy.setDistributorId(source.getDistributorId());
        copy.setFrozenAmount(source.getFrozenAmount());
        copy.setWithdrawableAmount(source.getWithdrawableAmount());
        copy.setPendingWithdrawAmount(source.getPendingWithdrawAmount());
        copy.setArrearsAmount(source.getArrearsAmount());
        copy.setVersion(source.getVersion());
        copy.setStatus(source.getStatus());
        return copy;
    }

    private static LedgerEntryEntity copyEntry(LedgerEntryEntity source) {
        LedgerEntryEntity copy = new LedgerEntryEntity();
        copy.setId(source.getId());
        copy.setTenantId(source.getTenantId());
        copy.setAccountId(source.getAccountId());
        copy.setDistributorId(source.getDistributorId());
        copy.setIdempotencyKey(source.getIdempotencyKey());
        copy.setBizType(source.getBizType());
        copy.setBizNo(source.getBizNo());
        copy.setBucket(source.getBucket());
        copy.setDeltaAmount(source.getDeltaAmount());
        copy.setBalanceBefore(source.getBalanceBefore());
        copy.setBalanceAfter(source.getBalanceAfter());
        return copy;
    }

    /**
     * 内存版“数据库 + 事务回滚”：所有 mapper 调用落到这里，校验真实表的唯一键与乐观锁语义。
     */
    private static final class Harness {
        private SettlementAccountEntity storedAccount;
        private final List<LedgerEntryEntity> entries = new ArrayList<>();
        private final Map<String, LedgerEntryEntity> entriesByKey = new LinkedHashMap<>();
        private boolean rejectUpdate;
        private long nextAccountId = 100L;
        private long nextEntryId = 1L;

        private SettlementAccountEntity snapshotAccount;
        private List<LedgerEntryEntity> snapshotEntries;
        private Map<String, LedgerEntryEntity> snapshotEntriesByKey;

        void seedAccount(long frozen, long withdrawable, long pending, long arrears) {
            SettlementAccountEntity account = new SettlementAccountEntity();
            account.setId(99L);
            account.setTenantId(TENANT_ID);
            account.setDistributorId(DISTRIBUTOR_ID);
            account.setFrozenAmount(frozen);
            account.setWithdrawableAmount(withdrawable);
            account.setPendingWithdrawAmount(pending);
            account.setArrearsAmount(arrears);
            account.setVersion(0);
            account.setStatus(SettlementAccountStatus.NORMAL);
            storedAccount = account;
            seedOpeningEntry(SettlementBucket.FROZEN, frozen);
            seedOpeningEntry(SettlementBucket.WITHDRAWABLE, withdrawable);
            seedOpeningEntry(SettlementBucket.PENDING_WITHDRAW, pending);
            seedOpeningEntry(SettlementBucket.ARREARS, arrears);
        }

        private void seedOpeningEntry(SettlementBucket bucket, long amount) {
            if (amount == 0) {
                return;
            }
            LedgerEntryEntity entry = new LedgerEntryEntity();
            entry.setId(nextEntryId++);
            entry.setTenantId(TENANT_ID);
            entry.setAccountId(99L);
            entry.setDistributorId(DISTRIBUTOR_ID);
            entry.setIdempotencyKey("OPEN:" + bucket.name());
            entry.setBizType(LedgerBizType.MANUAL_CLEARANCE);
            entry.setBizNo("OPENING");
            entry.setBucket(bucket);
            entry.setDeltaAmount(amount);
            entry.setBalanceBefore(0L);
            entry.setBalanceAfter(amount);
            entries.add(entry);
            entriesByKey.put(entry.getIdempotencyKey(), entry);
        }

        synchronized SettlementAccountEntity selectAccount() {
            return copyAccount(storedAccount);
        }

        synchronized int insertAccount(SettlementAccountEntity entity) {
            if (storedAccount != null) {
                throw new DuplicateKeyException("uk_tenant_dist");
            }
            entity.setId(nextAccountId++);
            storedAccount = copyAccount(entity);
            return 1;
        }

        synchronized int updateAccount(SettlementAccountEntity entity) {
            if (rejectUpdate) {
                return 0;
            }
            if (storedAccount == null || !storedAccount.getId().equals(entity.getId())
                    || !storedAccount.getVersion().equals(entity.getVersion())) {
                return 0;
            }
            SettlementAccountEntity saved = copyAccount(entity);
            saved.setVersion(storedAccount.getVersion() + 1);
            storedAccount = saved;
            return 1;
        }

        synchronized Long countMatchingKeys(AbstractWrapper<?, ?, ?> wrapper) {
            Set<String> existingKeys = new LinkedHashSet<>(entriesByKey.keySet());
            existingKeys.retainAll(new HashSet<>(wrapper.getParamNameValuePairs().values().stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .toList()));
            return (long) existingKeys.size();
        }

        synchronized int insertEntry(LedgerEntryEntity entity) {
            if (entriesByKey.containsKey(entity.getIdempotencyKey())) {
                throw new DuplicateKeyException("uk_tenant_idem");
            }
            entity.setId(nextEntryId++);
            LedgerEntryEntity copy = copyEntry(entity);
            entries.add(copy);
            entriesByKey.put(copy.getIdempotencyKey(), copy);
            return 1;
        }

        synchronized long ledgerEntryCount() {
            return entries.stream().filter(e -> !e.getIdempotencyKey().startsWith("OPEN:")).count();
        }

        synchronized void beginSnapshot() {
            snapshotAccount = copyAccount(storedAccount);
            snapshotEntries = new ArrayList<>(entries);
            snapshotEntriesByKey = new LinkedHashMap<>(entriesByKey);
        }

        synchronized void clearSnapshot() {
            snapshotAccount = null;
            snapshotEntries = null;
            snapshotEntriesByKey = null;
        }

        synchronized void rollbackToSnapshot() {
            storedAccount = snapshotAccount;
            entries.clear();
            entries.addAll(snapshotEntries);
            entriesByKey.clear();
            entriesByKey.putAll(snapshotEntriesByKey);
            snapshotAccount = null;
            snapshotEntries = null;
            snapshotEntriesByKey = null;
        }
    }

    private static final class FakeTxManager implements org.springframework.transaction.PlatformTransactionManager {
        private final Harness harness;

        private FakeTxManager(Harness harness) {
            this.harness = harness;
        }

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            harness.beginSnapshot();
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            harness.clearSnapshot();
        }

        @Override
        public void rollback(TransactionStatus status) {
            harness.rollbackToSnapshot();
        }
    }
}
