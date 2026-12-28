package com.ld.dms.settlement.application.clearance;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.settlement.application.account.SettlementAccountLockHelper;
import com.ld.dms.settlement.application.account.SettlementAccountService;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ManualClearanceServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long DISTRIBUTOR_ID = 55L;
    private static final long OPERATOR_ID = 9L;

    private Harness harness;
    private SettlementAccountMapper accountMapper;
    private LedgerEntryMapper ledgerEntryMapper;
    private RLock lock;
    private ManualClearanceService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SettlementAccountEntity.class);
        TableInfoHelper.initTableInfo(assistant, LedgerEntryEntity.class);
    }

    @BeforeEach
    void setUp() throws Exception {
        harness = new Harness();
        accountMapper = mock(SettlementAccountMapper.class);
        ledgerEntryMapper = mock(LedgerEntryMapper.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        lock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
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
        when(ledgerEntryMapper.insert(any(LedgerEntryEntity.class))).thenAnswer(invocation -> {
            LedgerEntryEntity entity = invocation.getArgument(0);
            return harness.insertEntry(entity);
        });

        DistributorStatusFacade distributorStatusFacade = mock(DistributorStatusFacade.class);
        when(distributorStatusFacade.findStatus(TENANT_ID, DISTRIBUTOR_ID))
                .thenReturn(Optional.of(DistributorStatus.ACTIVE));
        SettlementAccountLockHelper lockHelper = new SettlementAccountLockHelper(redissonClient, 2000L, 15000L);
        SettlementAccountService accountService =
                new SettlementAccountService(accountMapper, lockHelper, distributorStatusFacade);
        service = new ManualClearanceService(lockHelper, distributorStatusFacade, accountService,
                accountMapper, ledgerEntryMapper, new FakeTxManager(harness));
    }

    @Test
    void clearsThreeBucketsAndWritesConservedLedgerEntries() {
        harness.seedAccount(1000L, 500L, 0L, 300L);

        ManualClearanceResult result = service.clearAccount(TENANT_ID, DISTRIBUTOR_ID, OPERATOR_ID, "清退核销");

        assertThat(result.tenantId()).isEqualTo(TENANT_ID);
        assertThat(result.distributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(result.clearedFrozenAmount()).isEqualTo(1000L);
        assertThat(result.clearedWithdrawableAmount()).isEqualTo(500L);
        assertThat(result.clearedArrearsAmount()).isEqualTo(300L);
        assertThat(result.accountSnapshot().frozenAmount()).isZero();
        assertThat(result.accountSnapshot().withdrawableAmount()).isZero();
        assertThat(result.accountSnapshot().pendingWithdrawAmount()).isZero();
        assertThat(result.accountSnapshot().arrearsAmount()).isZero();
        assertThat(harness.account.getFrozenAmount()).isZero();
        assertThat(harness.account.getWithdrawableAmount()).isZero();
        assertThat(harness.account.getArrearsAmount()).isZero();

        assertThat(harness.entries).hasSize(3);
        assertEntry(harness.entries.get(0), SettlementBucket.FROZEN, 1000L);
        assertEntry(harness.entries.get(1), SettlementBucket.WITHDRAWABLE, 500L);
        assertEntry(harness.entries.get(2), SettlementBucket.ARREARS, 300L);
        String bizNo = harness.entries.get(0).getBizNo();
        assertThat(bizNo).startsWith("CLR");
        assertThat(harness.entries).allMatch(e -> bizNo.equals(e.getBizNo()));
        assertThat(harness.entries).allMatch(e ->
                e.getIdempotencyKey().equals("MANUAL_CLEARANCE:" + bizNo + ":" + e.getBucket().name()));
        verify(lock).unlock();
    }

    @Test
    void clearsMissingOrAllZeroAccountIdempotentlyWithoutLedgerEntries() {
        ManualClearanceResult missing =
                service.clearAccount(TENANT_ID, DISTRIBUTOR_ID, OPERATOR_ID, "清退核销");
        assertThat(missing.clearedFrozenAmount()).isZero();
        assertThat(missing.clearedWithdrawableAmount()).isZero();
        assertThat(missing.clearedArrearsAmount()).isZero();
        assertThat(missing.accountSnapshot().frozenAmount()).isZero();
        assertThat(harness.entries).isEmpty();

        harness.seedAccount(0L, 0L, 0L, 0L);
        ManualClearanceResult zero =
                service.clearAccount(TENANT_ID, DISTRIBUTOR_ID, OPERATOR_ID, "清退核销");
        assertThat(zero.clearedFrozenAmount()).isZero();
        assertThat(zero.clearedWithdrawableAmount()).isZero();
        assertThat(zero.clearedArrearsAmount()).isZero();
        assertThat(harness.entries).isEmpty();
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void rejectsPendingWithdrawAmountWith42216() {
        harness.seedAccount(100L, 200L, 50L, 300L);

        assertBusinessError(() -> service.clearAccount(TENANT_ID, DISTRIBUTOR_ID, OPERATOR_ID, "清退核销"),
                ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED);

        assertThat(harness.entries).isEmpty();
        assertThat(harness.account.getFrozenAmount()).isEqualTo(100L);
        assertThat(harness.account.getWithdrawableAmount()).isEqualTo(200L);
        assertThat(harness.account.getPendingWithdrawAmount()).isEqualTo(50L);
        assertThat(harness.account.getArrearsAmount()).isEqualTo(300L);
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        verify(lock).unlock();
    }

    @Test
    void rejectsBlankReasonWith400() throws Exception {
        harness.seedAccount(100L, 0L, 0L, 0L);

        assertBusinessError(() -> service.clearAccount(TENANT_ID, DISTRIBUTOR_ID, OPERATOR_ID, "  "),
                ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.clearAccount(TENANT_ID, DISTRIBUTOR_ID, OPERATOR_ID, null),
                ErrorCode.BAD_REQUEST);

        verify(lock, never()).tryLock(anyLong(), anyLong(), any(TimeUnit.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void optimisticLockZeroRowUpdateThrows409AndRollsBackEntries() {
        harness.seedAccount(1000L, 500L, 0L, 300L);
        harness.rejectUpdate = true;

        assertBusinessError(() -> service.clearAccount(TENANT_ID, DISTRIBUTOR_ID, OPERATOR_ID, "清退核销"),
                ErrorCode.CONFLICT);

        assertThat(harness.entries).isEmpty();
        assertThat(harness.account.getFrozenAmount()).isEqualTo(1000L);
        assertThat(harness.account.getWithdrawableAmount()).isEqualTo(500L);
        assertThat(harness.account.getArrearsAmount()).isEqualTo(300L);
        verify(lock).unlock();
    }

    private static void assertEntry(LedgerEntryEntity entry, SettlementBucket bucket, long amount) {
        assertThat(entry.getBucket()).isEqualTo(bucket);
        assertThat(entry.getBizType()).isEqualTo(LedgerBizType.MANUAL_CLEARANCE);
        assertThat(entry.getDeltaAmount()).isEqualTo(-amount);
        assertThat(entry.getBalanceBefore()).isEqualTo(amount);
        assertThat(entry.getBalanceAfter()).isZero();
        assertThat(entry.getBalanceBefore() + entry.getDeltaAmount()).isEqualTo(entry.getBalanceAfter());
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,
                                            ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }

    private static final class Harness {
        private SettlementAccountEntity account;
        private final List<LedgerEntryEntity> entries = new ArrayList<>();
        private boolean rejectUpdate;
        private SettlementAccountEntity snapshotAccount;
        private List<LedgerEntryEntity> snapshotEntries;

        void seedAccount(long frozen, long withdrawable, long pending, long arrears) {
            SettlementAccountEntity entity = new SettlementAccountEntity();
            entity.setId(99L);
            entity.setTenantId(TENANT_ID);
            entity.setDistributorId(DISTRIBUTOR_ID);
            entity.setFrozenAmount(frozen);
            entity.setWithdrawableAmount(withdrawable);
            entity.setPendingWithdrawAmount(pending);
            entity.setArrearsAmount(arrears);
            entity.setVersion(0);
            entity.setStatus(SettlementAccountStatus.NORMAL);
            account = copyAccount(entity);
            entries.clear();
        }

        synchronized SettlementAccountEntity selectAccount() {
            return copyAccount(account);
        }

        synchronized int insertAccount(SettlementAccountEntity entity) {
            if (account != null) {
                return 0;
            }
            entity.setId(100L);
            account = copyAccount(entity);
            return 1;
        }

        synchronized int updateAccount(SettlementAccountEntity entity) {
            if (rejectUpdate || account == null || !account.getId().equals(entity.getId())
                    || !account.getVersion().equals(entity.getVersion())) {
                return 0;
            }
            SettlementAccountEntity saved = copyAccount(entity);
            saved.setVersion(account.getVersion() + 1);
            account = saved;
            return 1;
        }

        synchronized int insertEntry(LedgerEntryEntity entity) {
            entity.setId((long) entries.size() + 1L);
            entries.add(copyEntry(entity));
            return 1;
        }

        synchronized void beginSnapshot() {
            snapshotAccount = copyAccount(account);
            snapshotEntries = new ArrayList<>(entries);
        }

        synchronized void rollbackToSnapshot() {
            account = snapshotAccount;
            entries.clear();
            entries.addAll(snapshotEntries);
            snapshotAccount = null;
            snapshotEntries = null;
        }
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

    private static final class FakeTxManager implements PlatformTransactionManager {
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
        }

        @Override
        public void rollback(TransactionStatus status) {
            harness.rollbackToSnapshot();
        }
    }
}
