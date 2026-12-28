package com.ld.dms.settlement.application.withdrawal;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.security.PiiCryptoService;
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
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WithdrawalRequestServiceTest {

    private static final long TENANT_ID = 42L;
    private static final long DISTRIBUTOR_ID = 7L;
    private static final long REVIEWER_ID = 900L;
    private static final long WITHDRAWAL_ID = 555L;

    private SettlementAccountMapper accountMapper;
    private LedgerEntryMapper ledgerEntryMapper;
    private WithdrawalRequestMapper withdrawalRequestMapper;
    private TenantQueryFacade tenantQueryFacade;
    private DistributorStatusFacade distributorStatusFacade;
    private RLock lock;
    private RedissonClient redissonClient;
    private PayeeInfoCodec payeeInfoCodec;
    private FakeTxManager txManager;
    private WithdrawalRequestService service;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SettlementAccountEntity.class);
        TableInfoHelper.initTableInfo(assistant, WithdrawalRequestEntity.class);
    }

    @BeforeEach
    void setUp() throws Exception {
        TenantContext.clear();
        accountMapper = mock(SettlementAccountMapper.class);
        ledgerEntryMapper = mock(LedgerEntryMapper.class);
        withdrawalRequestMapper = mock(WithdrawalRequestMapper.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        distributorStatusFacade = mock(DistributorStatusFacade.class);
        lock = mock(RLock.class);
        redissonClient = mock(RedissonClient.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        PiiCryptoService crypto = new PiiCryptoService("unit-test-master-key", "unit-test-hmac-salt");
        payeeInfoCodec = new PayeeInfoCodec(crypto, new ObjectMapper());
        txManager = new FakeTxManager();

        when(distributorStatusFacade.findStatus(TENANT_ID, DISTRIBUTOR_ID))
                .thenReturn(Optional.of(DistributorStatus.ACTIVE));
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(1000L, 50, 0L));
        when(accountMapper.selectOne(any())).thenReturn(account(5000L, 0L));
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenReturn(1);
        when(withdrawalRequestMapper.selectCount(any())).thenReturn(0L);
        when(withdrawalRequestMapper.insert(any(WithdrawalRequestEntity.class))).thenAnswer(inv -> {
            WithdrawalRequestEntity entity = inv.getArgument(0);
            entity.setId(WITHDRAWAL_ID);
            return 1;
        });
        when(ledgerEntryMapper.insert(any(LedgerEntryEntity.class))).thenReturn(1);

        service = new WithdrawalRequestService(
                new SettlementAccountLockHelper(redissonClient, 2000L, 15000L),
                mock(SettlementAccountService.class),
                accountMapper,
                ledgerEntryMapper,
                withdrawalRequestMapper,
                tenantQueryFacade,
                distributorStatusFacade,
                payeeInfoCodec,
                txManager);

        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(WithdrawalRequestService.class)).addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(WithdrawalRequestService.class)).detachAppender(logAppender);
        TenantContext.clear();
    }

    @Test
    void manualReviewApplyFreezesBalanceWritesTwoLedgerEntriesAndPersistsPendingReview() {
        WithdrawalOperationResult result = service.applyWithdrawal(command(3000L));

        assertThat(result.withdrawalId()).isEqualTo(WITHDRAWAL_ID);
        assertThat(result.withdrawNo()).startsWith("WD");
        assertThat(result.status()).isEqualTo(WithdrawalStatus.PENDING_REVIEW);
        assertThat(result.applyAmount()).isEqualTo(3000L);
        assertThat(result.feeAmount()).isEqualTo(15L);
        assertThat(result.actualAmount()).isEqualTo(2985L);
        assertThat(result.autoApproved()).isFalse();

        ArgumentCaptor<SettlementAccountEntity> accountCaptor = ArgumentCaptor.forClass(SettlementAccountEntity.class);
        verify(accountMapper).updateById(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getWithdrawableAmount()).isEqualTo(2000L);
        assertThat(accountCaptor.getValue().getPendingWithdrawAmount()).isEqualTo(3000L);

        ArgumentCaptor<WithdrawalRequestEntity> reqCaptor = ArgumentCaptor.forClass(WithdrawalRequestEntity.class);
        verify(withdrawalRequestMapper).insert(reqCaptor.capture());
        WithdrawalRequestEntity saved = reqCaptor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(saved.getDistributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(saved.getAccountId()).isEqualTo(100L);
        assertThat(saved.getStatus()).isEqualTo(WithdrawalStatus.PENDING_REVIEW);
        assertThat(saved.getPayoutChannel()).isEqualTo(PayoutChannel.WECHAT);
        assertThat(saved.getPayeeInfoEncrypted()).isNotBlank().doesNotContain("oAuthOpenId1234567890");
        assertThat(saved.getPayeeInfoMasked()).contains("oAut****7890").doesNotContain("oAuthOpenId1234567890");

        List<LedgerEntryEntity> entries = capturedLedgerEntries(2);
        assertLedgerDelta(entries.get(0), LedgerBizType.WITHDRAW_FREEZE, SettlementBucket.WITHDRAWABLE,
                -3000L, 5000L, 2000L);
        assertLedgerDelta(entries.get(1), LedgerBizType.WITHDRAW_FREEZE, SettlementBucket.PENDING_WITHDRAW,
                3000L, 0L, 3000L);
        assertThat(entries.get(0).getIdempotencyKey())
                .isEqualTo("WITHDRAW_FREEZE:" + result.withdrawNo() + ":WITHDRAWABLE");
        assertThat(entries.get(1).getIdempotencyKey())
                .isEqualTo("WITHDRAW_FREEZE:" + result.withdrawNo() + ":PENDING_WITHDRAW");
        assertThat(entries).allMatch(e -> e.getBizNo().equals(result.withdrawNo()));
        assertThat(entries).allMatch(e -> e.getAccountId().equals(100L));
        verify(lock).unlock();
        assertThat(txManager.commitCount).isEqualTo(1);
    }

    @Test
    void autoApproveThresholdPersistsApprovedStatus() {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(1000L, 0, 10_000L));

        WithdrawalOperationResult result = service.applyWithdrawal(command(5000L));

        assertThat(result.status()).isEqualTo(WithdrawalStatus.APPROVED);
        assertThat(result.autoApproved()).isTrue();
        assertThat(result.feeAmount()).isZero();
        assertThat(result.actualAmount()).isEqualTo(5000L);
        ArgumentCaptor<WithdrawalRequestEntity> reqCaptor = ArgumentCaptor.forClass(WithdrawalRequestEntity.class);
        verify(withdrawalRequestMapper).insert(reqCaptor.capture());
        assertThat(reqCaptor.getValue().getStatus()).isEqualTo(WithdrawalStatus.APPROVED);
        List<LedgerEntryEntity> entries = capturedLedgerEntries(2);
        assertLedgerDelta(entries.get(0), LedgerBizType.WITHDRAW_FREEZE, SettlementBucket.WITHDRAWABLE,
                -5000L, 5000L, 0L);
        assertLedgerDelta(entries.get(1), LedgerBizType.WITHDRAW_FREEZE, SettlementBucket.PENDING_WITHDRAW,
                5000L, 0L, 5000L);
    }

    @Test
    void autoApproveAtExactLimitIsApproved() {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(1000L, 0, 3000L));

        WithdrawalOperationResult result = service.applyWithdrawal(command(3000L));

        assertThat(result.status()).isEqualTo(WithdrawalStatus.APPROVED);
        assertThat(result.autoApproved()).isTrue();
    }

    @Test
    void nonActiveDistributorThrows40305() {
        when(distributorStatusFacade.findStatus(TENANT_ID, DISTRIBUTOR_ID))
                .thenReturn(Optional.of(DistributorStatus.FROZEN));

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        verify(tenantQueryFacade, never()).getTenantSetting(anyLong());
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void missingDistributorThrows404() {
        when(distributorStatusFacade.findStatus(TENANT_ID, DISTRIBUTOR_ID)).thenReturn(Optional.empty());

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.NOT_FOUND);
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
    }

    @Test
    void frozenAccountThrows42210() {
        SettlementAccountEntity frozen = account(5000L, 0L);
        frozen.setStatus(SettlementAccountStatus.FROZEN);
        when(accountMapper.selectOne(any())).thenReturn(frozen);

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.SETTLEMENT_ACCOUNT_FROZEN);
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
    }

    @Test
    void arrearsAccountThrows42211() {
        SettlementAccountEntity withArrears = account(5000L, 0L);
        withArrears.setArrearsAmount(100L);
        when(accountMapper.selectOne(any())).thenReturn(withArrears);

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.SETTLEMENT_HAS_ARREARS);
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
    }

    @Test
    void insufficientWithdrawableBalanceThrows42212() {
        when(accountMapper.selectOne(any())).thenReturn(account(2000L, 0L));

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.SETTLEMENT_INSUFFICIENT_BALANCE);
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void missingAccountTreatedAsZeroWithdrawableThrows42212() {
        when(accountMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.SETTLEMENT_INSUFFICIENT_BALANCE);
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
    }

    @Test
    void existingInProgressWithdrawalThrows42213() {
        when(withdrawalRequestMapper.selectCount(any())).thenReturn(1L);

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)),
                ErrorCode.WITHDRAWAL_IN_PROGRESS_EXISTS);
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void amountBelowMinimumThrows42214() {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(5000L, 0, 0L));

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.WITHDRAWAL_AMOUNT_INVALID);
        verify(accountMapper, never()).selectOne(any());
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
    }

    @Test
    void actualAmountBelowOneCentThrows42214() {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(0L, 10_000, 0L));

        assertBusinessError(() -> service.applyWithdrawal(command(1L)), ErrorCode.WITHDRAWAL_AMOUNT_INVALID);
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
    }

    @Test
    void zeroOrNegativeApplyAmountThrows42214() {
        assertBusinessError(() -> service.applyWithdrawal(command(0L)), ErrorCode.WITHDRAWAL_AMOUNT_INVALID);
        assertBusinessError(() -> service.applyWithdrawal(command(-10L)), ErrorCode.WITHDRAWAL_AMOUNT_INVALID);
        verify(accountMapper, never()).selectOne(any());
    }

    @Test
    void approvePendingReviewTransitionsToApprovedWithReviewerAndTimestamp() {
        WithdrawalRequestEntity withdrawal = withdrawal(WithdrawalStatus.PENDING_REVIEW, 3000L);
        when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal);

        WithdrawalOperationResult result = service.approveWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID);

        assertThat(result.withdrawalId()).isEqualTo(WITHDRAWAL_ID);
        assertThat(result.withdrawNo()).isEqualTo("WD-1");
        assertThat(result.status()).isEqualTo(WithdrawalStatus.APPROVED);
        assertThat(result.autoApproved()).isFalse();
        ArgumentCaptor<WithdrawalRequestEntity> captor = ArgumentCaptor.forClass(WithdrawalRequestEntity.class);
        verify(withdrawalRequestMapper).updateById(captor.capture());
        WithdrawalRequestEntity updated = captor.getValue();
        assertThat(updated.getStatus()).isEqualTo(WithdrawalStatus.APPROVED);
        assertThat(updated.getReviewerId()).isEqualTo(REVIEWER_ID);
        assertThat(updated.getReviewedAt()).isNotNull();
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        verify(lock).unlock();
    }

    @Test
    void rejectPendingReviewRefundsWithdrawableAndWritesTwoRefundEntries() {
        WithdrawalRequestEntity withdrawal = withdrawal(WithdrawalStatus.PENDING_REVIEW, 3000L);
        when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal);
        when(accountMapper.selectOne(any())).thenReturn(account(2000L, 3000L));

        WithdrawalOperationResult result = service.rejectWithdrawal(
                TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "  资料有误  ");

        assertThat(result.status()).isEqualTo(WithdrawalStatus.REJECTED);
        ArgumentCaptor<SettlementAccountEntity> accountCaptor = ArgumentCaptor.forClass(SettlementAccountEntity.class);
        verify(accountMapper).updateById(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getWithdrawableAmount()).isEqualTo(5000L);
        assertThat(accountCaptor.getValue().getPendingWithdrawAmount()).isZero();

        List<LedgerEntryEntity> entries = capturedLedgerEntries(2);
        assertLedgerDelta(entries.get(0), LedgerBizType.WITHDRAW_REFUND, SettlementBucket.PENDING_WITHDRAW,
                -3000L, 3000L, 0L);
        assertLedgerDelta(entries.get(1), LedgerBizType.WITHDRAW_REFUND, SettlementBucket.WITHDRAWABLE,
                3000L, 2000L, 5000L);
        assertThat(entries.get(0).getIdempotencyKey()).isEqualTo("WITHDRAW_REFUND:WD-1:PENDING_WITHDRAW");
        assertThat(entries.get(1).getIdempotencyKey()).isEqualTo("WITHDRAW_REFUND:WD-1:WITHDRAWABLE");
        assertThat(entries).allMatch(e -> e.getBizNo().equals("WD-1"));

        ArgumentCaptor<WithdrawalRequestEntity> captor = ArgumentCaptor.forClass(WithdrawalRequestEntity.class);
        verify(withdrawalRequestMapper).updateById(captor.capture());
        WithdrawalRequestEntity updated = captor.getValue();
        assertThat(updated.getStatus()).isEqualTo(WithdrawalStatus.REJECTED);
        assertThat(updated.getReviewerId()).isEqualTo(REVIEWER_ID);
        assertThat(updated.getReviewedAt()).isNotNull();
        assertThat(updated.getRejectOrTerminateReason()).isEqualTo("资料有误");
    }

    @Test
    void rejectBlankReasonThrows400() {
        assertBusinessError(() -> service.rejectWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "   "),
                ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.rejectWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, null),
                ErrorCode.BAD_REQUEST);
        verify(withdrawalRequestMapper, never()).selectOne(any());
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
    }

    @Test
    void terminatePayFailedRefundsWithdrawableAndWritesTwoRefundEntries() {
        WithdrawalRequestEntity withdrawal = withdrawal(WithdrawalStatus.PAY_FAILED, 3000L);
        when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal);
        when(accountMapper.selectOne(any())).thenReturn(account(1250L, 3000L));

        WithdrawalOperationResult result = service.terminateFailedWithdrawal(
                TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "渠道多次失败");

        assertThat(result.status()).isEqualTo(WithdrawalStatus.TERMINATED);
        assertThat(result.autoApproved()).isFalse();
        ArgumentCaptor<SettlementAccountEntity> accountCaptor = ArgumentCaptor.forClass(SettlementAccountEntity.class);
        verify(accountMapper).updateById(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getWithdrawableAmount()).isEqualTo(4250L);
        assertThat(accountCaptor.getValue().getPendingWithdrawAmount()).isZero();

        List<LedgerEntryEntity> entries = capturedLedgerEntries(2);
        assertLedgerDelta(entries.get(0), LedgerBizType.WITHDRAW_REFUND, SettlementBucket.PENDING_WITHDRAW,
                -3000L, 3000L, 0L);
        assertLedgerDelta(entries.get(1), LedgerBizType.WITHDRAW_REFUND, SettlementBucket.WITHDRAWABLE,
                3000L, 1250L, 4250L);

        ArgumentCaptor<WithdrawalRequestEntity> captor = ArgumentCaptor.forClass(WithdrawalRequestEntity.class);
        verify(withdrawalRequestMapper).updateById(captor.capture());
        WithdrawalRequestEntity updated = captor.getValue();
        assertThat(updated.getStatus()).isEqualTo(WithdrawalStatus.TERMINATED);
        assertThat(updated.getReviewerId()).isEqualTo(REVIEWER_ID);
        assertThat(updated.getReviewedAt()).isNotNull();
        assertThat(updated.getTerminatedAt()).isNotNull().isEqualTo(updated.getReviewedAt());
        assertThat(updated.getPaidAt()).isNull();
        assertThat(updated.getRejectOrTerminateReason()).isEqualTo("渠道多次失败");
    }

    @Test
    void terminateBlankReasonThrows400() {
        assertBusinessError(() -> service.terminateFailedWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, " "),
                ErrorCode.BAD_REQUEST);
        verify(withdrawalRequestMapper, never()).selectOne(any());
    }

    @Test
    void invalidStateApproveRejectTerminateThrow42215() {
        for (WithdrawalStatus status : WithdrawalStatus.values()) {
            if (status == WithdrawalStatus.PENDING_REVIEW) {
                continue;
            }
            when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal(status, 3000L));
            assertBusinessError(() -> service.approveWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID),
                    ErrorCode.WITHDRAWAL_STATE_INVALID);
            assertBusinessError(() -> service.rejectWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "驳回"),
                    ErrorCode.WITHDRAWAL_STATE_INVALID);
        }
        for (WithdrawalStatus status : WithdrawalStatus.values()) {
            if (status == WithdrawalStatus.PAY_FAILED) {
                continue;
            }
            when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal(status, 3000L));
            assertBusinessError(() -> service.terminateFailedWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "终止"),
                    ErrorCode.WITHDRAWAL_STATE_INVALID);
        }
        verify(withdrawalRequestMapper, never()).updateById(any(WithdrawalRequestEntity.class));
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void missingWithdrawalThrows404ForAllOperations() {
        when(withdrawalRequestMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.approveWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID),
                ErrorCode.NOT_FOUND);
        assertBusinessError(() -> service.rejectWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "驳回"),
                ErrorCode.NOT_FOUND);
        assertBusinessError(() -> service.terminateFailedWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "终止"),
                ErrorCode.NOT_FOUND);
        assertBusinessError(() -> service.getPayeePlaintext(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID),
                ErrorCode.NOT_FOUND);
    }

    @Test
    void optimisticLockConflictOnApplyThrows409AndSkipsInsert() {
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenReturn(0);

        assertBusinessError(() -> service.applyWithdrawal(command(3000L)), ErrorCode.CONFLICT);
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        verify(lock).unlock();
    }

    @Test
    void optimisticLockConflictOnRejectThrows409AndDoesNotWriteLedger() {
        when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal(WithdrawalStatus.PENDING_REVIEW, 3000L));
        when(accountMapper.selectOne(any())).thenReturn(account(2000L, 3000L));
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenReturn(0);

        assertBusinessError(() -> service.rejectWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "驳回"),
                ErrorCode.CONFLICT);
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        verify(withdrawalRequestMapper, never()).updateById(any(WithdrawalRequestEntity.class));
    }

    @Test
    void rejectWhenPendingWithdrawInsufficientThrows409WithoutTouchingLedger() {
        when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal(WithdrawalStatus.PENDING_REVIEW, 3000L));
        when(accountMapper.selectOne(any())).thenReturn(account(2000L, 1000L));

        assertBusinessError(() -> service.rejectWithdrawal(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID, "驳回"),
                ErrorCode.CONFLICT);
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void getPayeePlaintextDecryptsAndLogsAuditWithoutLeakingPlaintext() {
        PayeeInfo raw = new PayeeInfo(null, null, "招商银行", "6225880012348899", null, "张三丰");
        EncodedPayeeInfo encoded = payeeInfoCodec.validateAndEncode(PayoutChannel.BANK, raw);
        WithdrawalRequestEntity withdrawal = withdrawal(WithdrawalStatus.APPROVED, 3000L);
        withdrawal.setPayoutChannel(PayoutChannel.BANK);
        withdrawal.setPayeeInfoEncrypted(encoded.encrypted());
        withdrawal.setPayeeInfoMasked(encoded.masked());
        when(withdrawalRequestMapper.selectOne(any())).thenReturn(withdrawal);

        PayeePlaintextView view = service.getPayeePlaintext(TENANT_ID, WITHDRAWAL_ID, REVIEWER_ID);

        assertThat(view.withdrawalId()).isEqualTo(WITHDRAWAL_ID);
        assertThat(view.withdrawNo()).isEqualTo("WD-1");
        assertThat(view.payoutChannel()).isEqualTo(PayoutChannel.BANK);
        assertThat(view.payeeInfo()).isEqualTo(raw);

        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.get(0);
        assertThat(event.getFormattedMessage())
                .contains("AUDIT payee_plaintext_viewed")
                .contains("tenantId=42")
                .contains("withdrawalId=555")
                .contains("withdrawNo=WD-1")
                .contains("operatorId=900");
        assertThat(event.getFormattedMessage())
                .doesNotContain("6225880012348899")
                .doesNotContain("招商银行")
                .doesNotContain("张三丰");
        verify(withdrawalRequestMapper, never()).updateById(any(WithdrawalRequestEntity.class));
        verify(accountMapper, never()).selectOne(any());
    }

    private ApplyWithdrawalCommand command(long applyAmount) {
        return new ApplyWithdrawalCommand(
                TENANT_ID,
                DISTRIBUTOR_ID,
                applyAmount,
                PayoutChannel.WECHAT,
                new PayeeInfo("oAuthOpenId1234567890", null, null, null, "张三丰", null));
    }

    private static TenantSettingSnapshot setting(long minAmount, int feeRateBps, long autoApproveLimit) {
        return new TenantSettingSnapshot(TENANT_ID, false, false, 7, 3, minAmount, feeRateBps, autoApproveLimit);
    }

    private static SettlementAccountEntity account(long withdrawable, long pending) {
        SettlementAccountEntity account = new SettlementAccountEntity();
        account.setId(100L);
        account.setTenantId(TENANT_ID);
        account.setDistributorId(DISTRIBUTOR_ID);
        account.setFrozenAmount(0L);
        account.setWithdrawableAmount(withdrawable);
        account.setPendingWithdrawAmount(pending);
        account.setArrearsAmount(0L);
        account.setVersion(0);
        account.setStatus(SettlementAccountStatus.NORMAL);
        return account;
    }

    private static WithdrawalRequestEntity withdrawal(WithdrawalStatus status, long applyAmount) {
        WithdrawalRequestEntity entity = new WithdrawalRequestEntity();
        entity.setId(WITHDRAWAL_ID);
        entity.setTenantId(TENANT_ID);
        entity.setWithdrawNo("WD-1");
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setAccountId(100L);
        entity.setApplyAmount(applyAmount);
        entity.setFeeAmount(0L);
        entity.setActualAmount(applyAmount);
        entity.setPayoutChannel(PayoutChannel.WECHAT);
        entity.setStatus(status);
        return entity;
    }

    private List<LedgerEntryEntity> capturedLedgerEntries(int expected) {
        ArgumentCaptor<LedgerEntryEntity> captor = ArgumentCaptor.forClass(LedgerEntryEntity.class);
        verify(ledgerEntryMapper, times(expected)).insert(captor.capture());
        return new ArrayList<>(captor.getAllValues());
    }

    private static void assertLedgerDelta(LedgerEntryEntity entry, LedgerBizType bizType, SettlementBucket bucket,
                                          long delta, long before, long after) {
        assertThat(entry.getBizType()).isEqualTo(bizType);
        assertThat(entry.getBucket()).isEqualTo(bucket);
        assertThat(entry.getDeltaAmount()).isEqualTo(delta);
        assertThat(entry.getBalanceBefore()).isEqualTo(before);
        assertThat(entry.getBalanceAfter()).isEqualTo(after);
        assertThat(entry.getBalanceBefore() + entry.getDeltaAmount()).isEqualTo(entry.getBalanceAfter());
        assertThat(entry.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(entry.getDistributorId()).isEqualTo(DISTRIBUTOR_ID);
    }

    private static void assertBusinessError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(expected);
                    assertThat(be.getErrorCode().code()).isEqualTo(expected.code());
                    assertThat(be.getErrorCode().httpStatus()).isEqualTo(expected.httpStatus());
                });
    }

    private static final class FakeTxManager implements PlatformTransactionManager {
        int commitCount;
        int rollbackCount;

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            commitCount++;
        }

        @Override
        public void rollback(TransactionStatus status) {
            rollbackCount++;
        }
    }
}
