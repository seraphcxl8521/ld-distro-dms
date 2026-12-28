package com.ld.dms.settlement.application.payout;

import ch.qos.logback.classic.Level;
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
import com.ld.dms.settlement.api.PayoutChannelOutcome;
import com.ld.dms.settlement.api.PayoutChannelPort;
import com.ld.dms.settlement.api.PayoutQueryResult;
import com.ld.dms.settlement.api.PayoutSubmitCommand;
import com.ld.dms.settlement.api.PayoutSubmitResult;
import com.ld.dms.settlement.application.account.SettlementAccountLockHelper;
import com.ld.dms.settlement.domain.EncodedPayeeInfo;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayeeInfoCodec;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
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
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PayoutExecutionServiceTest {

    private static final long TENANT_ID = 42L;
    private static final long TENANT_B_ID = 99L;
    private static final long DISTRIBUTOR_ID = 7L;
    private static final long OPERATOR_ID = 900L;
    private static final long WITHDRAWAL_ID = 555L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 28, 12, 0, 0);

    private SettlementAccountMapper accountMapper;
    private LedgerEntryMapper ledgerEntryMapper;
    private WithdrawalRequestMapper withdrawalRequestMapper;
    private PayoutOrderMapper payoutOrderMapper;
    private PayoutChannelPort payoutChannelPort;
    private PayeeInfoCodec payeeInfoCodec;
    private ObjectMapper objectMapper;
    private RLock lock;
    private AtomicBoolean lockHeld;
    private TrackingTransactionTemplate txTemplate;
    private MutableClock clock;
    private PayoutExecutionService service;
    private ListAppender<ILoggingEvent> logAppender;

    private WithdrawalRequestEntity storedWithdrawal;
    private SettlementAccountEntity storedAccount;
    private final Map<Long, PayoutOrderEntity> storedPayouts = new HashMap<>();
    private final List<LedgerEntryEntity> insertedLedgerEntries = new ArrayList<>();
    private final AtomicLong payoutIdSeq = new AtomicLong(1000L);

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SettlementAccountEntity.class);
        TableInfoHelper.initTableInfo(assistant, WithdrawalRequestEntity.class);
        TableInfoHelper.initTableInfo(assistant, PayoutOrderEntity.class);
        TableInfoHelper.initTableInfo(assistant, LedgerEntryEntity.class);
    }

    @BeforeEach
    void setUp() throws Exception {
        TenantContext.clear();
        storedPayouts.clear();
        insertedLedgerEntries.clear();

        accountMapper = mock(SettlementAccountMapper.class);
        ledgerEntryMapper = mock(LedgerEntryMapper.class);
        withdrawalRequestMapper = mock(WithdrawalRequestMapper.class);
        payoutOrderMapper = mock(PayoutOrderMapper.class);
        payoutChannelPort = mock(PayoutChannelPort.class);

        objectMapper = new ObjectMapper();
        PiiCryptoService crypto = new PiiCryptoService("unit-test-master-key", "unit-test-hmac-salt");
        payeeInfoCodec = new PayeeInfoCodec(crypto, objectMapper);

        lock = mock(RLock.class);
        lockHeld = new AtomicBoolean(false);
        RedissonClient redissonClient = mock(RedissonClient.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenAnswer(inv -> {
            lockHeld.set(true);
            return true;
        });
        when(lock.isHeldByCurrentThread()).thenAnswer(inv -> lockHeld.get());
        org.mockito.Mockito.doAnswer(inv -> {
            lockHeld.set(false);
            return null;
        }).when(lock).unlock();

        txTemplate = new TrackingTransactionTemplate(new FakeTxManager());
        clock = new MutableClock(BASE_TIME.atZone(ZONE).toInstant(), ZONE);

        storedAccount = account(TENANT_ID, DISTRIBUTOR_ID, 2000L, 3000L);
        storedWithdrawal = approvedWithdrawal(TENANT_ID, WITHDRAWAL_ID, "WD-100", 3000L, 15L, 2985L);

        when(withdrawalRequestMapper.selectOne(any())).thenAnswer(inv -> storedWithdrawal);
        when(withdrawalRequestMapper.updateById(any(WithdrawalRequestEntity.class))).thenAnswer(inv -> {
            storedWithdrawal = inv.getArgument(0);
            return 1;
        });

        when(payoutOrderMapper.selectList(any())).thenAnswer(inv -> new ArrayList<>(storedPayouts.values()));
        when(payoutOrderMapper.insert(any(PayoutOrderEntity.class))).thenAnswer(inv -> {
            PayoutOrderEntity entity = inv.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(payoutIdSeq.incrementAndGet());
            }
            storedPayouts.put(entity.getId(), entity);
            return 1;
        });
        when(payoutOrderMapper.selectOne(any())).thenAnswer(inv -> {
            if (storedPayouts.isEmpty()) {
                return null;
            }
            return storedPayouts.values().stream()
                    .max((a, b) -> Long.compare(a.getId(), b.getId()))
                    .orElse(null);
        });
        when(payoutOrderMapper.updateById(any(PayoutOrderEntity.class))).thenAnswer(inv -> {
            PayoutOrderEntity entity = inv.getArgument(0);
            storedPayouts.put(entity.getId(), entity);
            return 1;
        });
        when(payoutOrderMapper.update(any(PayoutOrderEntity.class), any())).thenAnswer(inv -> {
            PayoutOrderEntity entity = inv.getArgument(0);
            storedPayouts.put(entity.getId(), entity);
            return 1;
        });

        when(accountMapper.selectOne(any())).thenAnswer(inv -> storedAccount);
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenAnswer(inv -> {
            storedAccount = inv.getArgument(0);
            return 1;
        });
        when(ledgerEntryMapper.selectCount(any())).thenAnswer(inv -> (long) insertedLedgerEntries.size());
        when(ledgerEntryMapper.insert(any(LedgerEntryEntity.class))).thenAnswer(inv -> {
            insertedLedgerEntries.add(inv.getArgument(0));
            return 1;
        });

        service = new PayoutExecutionService(
                new SettlementAccountLockHelper(redissonClient, 2000L, 15000L),
                accountMapper,
                ledgerEntryMapper,
                withdrawalRequestMapper,
                payoutOrderMapper,
                payoutChannelPort,
                payeeInfoCodec,
                objectMapper,
                txTemplate,
                clock);

        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(PayoutExecutionService.class)).addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(PayoutExecutionService.class)).detachAppender(logAppender);
        TenantContext.clear();
    }

    @Test
    void executeApprovedPayoutSuccessDeductsApplyAmountWritesLedgerAndCallsChannelOutsideTxAndLock() {
        AtomicBoolean inTxDuringSubmit = new AtomicBoolean(true);
        AtomicBoolean lockHeldDuringSubmit = new AtomicBoolean(true);
        when(payoutChannelPort.submitPayout(any(PayoutSubmitCommand.class))).thenAnswer(inv -> {
            inTxDuringSubmit.set(txTemplate.inTransaction);
            lockHeldDuringSubmit.set(lockHeld.get());
            PayoutSubmitCommand cmd = inv.getArgument(0);
            assertThat(cmd.tenantId()).isEqualTo(TENANT_ID);
            assertThat(cmd.payoutNo()).startsWith("PO");
            assertThat(cmd.channel()).isEqualTo(PayoutChannel.BANK);
            assertThat(cmd.amount()).isEqualTo(2985L);
            assertThat(cmd.payeeInfo()).contains("6225880012348899").contains("招商银行");
            return new PayoutSubmitResult(PayoutChannelOutcome.SUCCESS, "CH-TRADE-001", null, null);
        });

        PayoutExecutionResult result = service.executeApprovedPayout(TENANT_ID, WITHDRAWAL_ID);

        assertThat(inTxDuringSubmit.get()).isFalse();
        assertThat(lockHeldDuringSubmit.get()).isFalse();
        assertThat(txTemplate.executionCount).isEqualTo(2);

        assertThat(result.withdrawalId()).isEqualTo(WITHDRAWAL_ID);
        assertThat(result.payoutNo()).startsWith("PO");
        assertThat(result.attemptNo()).isEqualTo(1);
        assertThat(result.payoutStatus()).isEqualTo(PayoutOrderStatus.PAID);
        assertThat(result.withdrawalStatus()).isEqualTo(WithdrawalStatus.PAID);
        assertThat(result.channelTradeNo()).isEqualTo("CH-TRADE-001");
        assertThat(result.failCode()).isNull();
        assertThat(result.failMessage()).isNull();

        PayoutOrderEntity savedOrder = storedPayouts.get(result.payoutOrderId());
        assertThat(savedOrder.getAmount()).isEqualTo(2985L);
        assertThat(savedOrder.getPaidAt()).isEqualTo(BASE_TIME);
        assertThat(savedOrder.getNextQueryAt()).isNull();

        assertThat(storedWithdrawal.getStatus()).isEqualTo(WithdrawalStatus.PAID);
        assertThat(storedWithdrawal.getPaidAt()).isEqualTo(BASE_TIME);
        assertThat(storedWithdrawal.getPaidAt()).isEqualTo(savedOrder.getPaidAt());
        assertThat(storedWithdrawal.getTerminatedAt()).isNull();
        assertThat(storedAccount.getPendingWithdrawAmount()).isZero();
        assertThat(storedAccount.getWithdrawableAmount()).isEqualTo(2000L);

        assertThat(insertedLedgerEntries).hasSize(1);
        LedgerEntryEntity entry = insertedLedgerEntries.get(0);
        assertThat(entry.getBizType()).isEqualTo(LedgerBizType.WITHDRAW_SUCCESS);
        assertThat(entry.getBucket()).isEqualTo(SettlementBucket.PENDING_WITHDRAW);
        assertThat(entry.getDeltaAmount()).isEqualTo(-3000L);
        assertThat(entry.getBalanceBefore()).isEqualTo(3000L);
        assertThat(entry.getBalanceAfter()).isZero();
        assertThat(entry.getBalanceBefore() + entry.getDeltaAmount()).isEqualTo(entry.getBalanceAfter());
        assertThat(entry.getIdempotencyKey()).isEqualTo("WITHDRAW_SUCCESS:WD-100:PENDING_WITHDRAW");
        assertThat(entry.getBizNo()).isEqualTo("WD-100");
    }

    @Test
    void executeApprovedPayoutFailedMarksPayFailedAndKeepsPendingBalanceFrozen() {
        when(payoutChannelPort.submitPayout(any(PayoutSubmitCommand.class)))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.FAILED, null, "BANK_REJECTED", "卡号异常"));

        PayoutExecutionResult result = service.executeApprovedPayout(TENANT_ID, WITHDRAWAL_ID);

        assertThat(result.payoutStatus()).isEqualTo(PayoutOrderStatus.PAY_FAILED);
        assertThat(result.withdrawalStatus()).isEqualTo(WithdrawalStatus.PAY_FAILED);
        assertThat(result.failCode()).isEqualTo("BANK_REJECTED");
        assertThat(result.failMessage()).isEqualTo("卡号异常");
        assertThat(storedPayouts.get(result.payoutOrderId()).getNextQueryAt()).isNull();
        assertThat(storedPayouts.get(result.payoutOrderId()).getFailedAt()).isEqualTo(BASE_TIME);
        assertThat(storedWithdrawal.getStatus()).isEqualTo(WithdrawalStatus.PAY_FAILED);
        assertThat(storedWithdrawal.getPaidAt()).isNull();
        assertThat(storedWithdrawal.getTerminatedAt()).isNull();

        assertThat(storedAccount.getPendingWithdrawAmount()).isEqualTo(3000L);
        assertThat(storedAccount.getWithdrawableAmount()).isEqualTo(2000L);
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void executeApprovedPayoutUnknownOrExceptionMovesToPayingWithOneMinuteNextQueryAndNoPlaintextLeak() {
        when(payoutChannelPort.submitPayout(any(PayoutSubmitCommand.class)))
                .thenThrow(new RuntimeException("upstream rejected card=6225880112349876 openId=wx_secret_999 name=张三丰"));

        PayoutExecutionResult result = service.executeApprovedPayout(TENANT_ID, WITHDRAWAL_ID);

        assertThat(result.payoutStatus()).isEqualTo(PayoutOrderStatus.PAYING);
        assertThat(result.withdrawalStatus()).isEqualTo(WithdrawalStatus.PAYING);
        assertThat(result.failCode()).isEqualTo("CHANNEL_EXCEPTION");
        assertThat(result.failMessage()).isEqualTo("打款通道调用异常");
        assertThat(result.failMessage())
                .doesNotContain("6225880112349876")
                .doesNotContain("wx_secret_999")
                .doesNotContain("张三丰");
        assertThat(storedPayouts.get(result.payoutOrderId()).getFailMessage()).isEqualTo("打款通道调用异常");
        assertThat(storedPayouts.get(result.payoutOrderId()).getFailMessage())
                .doesNotContain("6225880112349876")
                .doesNotContain("wx_secret_999")
                .doesNotContain("张三丰");
        assertThat(storedPayouts.get(result.payoutOrderId()).getNextQueryAt())
                .isEqualTo(BASE_TIME.plusMinutes(1));
        assertThat(storedAccount.getPendingWithdrawAmount()).isEqualTo(3000L);
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));

        assertThat(logAppender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("PAYOUT_SUBMIT_EXCEPTION");
            assertThat(event.getFormattedMessage())
                    .doesNotContain("6225880012348899")
                    .doesNotContain("6225880112349876")
                    .doesNotContain("wx_secret_999")
                    .doesNotContain("招商银行")
                    .doesNotContain("张三丰");
        });
    }

    @Test
    void queryPayoutExceptionPersistsSafeFailMessageWithoutPiiLeak() {
        PayoutOrderEntity payingOrder = payoutOrder(TENANT_ID, 4001L, "PO-QUERY-ERR", WITHDRAWAL_ID, 1,
                PayoutOrderStatus.PAYING, BASE_TIME.minusMinutes(5));
        storedPayouts.put(payingOrder.getId(), payingOrder);
        storedWithdrawal.setStatus(WithdrawalStatus.PAYING);
        when(payoutOrderMapper.selectDueForQuery(any(), any(), anyInt())).thenReturn(List.of(
                new PayoutOrderMapper.PayoutQueryCandidate(4001L, TENANT_ID)));
        when(payoutChannelPort.queryPayout(anyLong(), anyString(), any(PayoutChannel.class)))
                .thenThrow(new RuntimeException("upstream rejected card=6225880112349876 openId=wx_secret_999 name=张三丰"));

        int processed = service.queryAndReconcileDuePayouts(10);

        assertThat(processed).isEqualTo(1);
        PayoutOrderEntity saved = storedPayouts.get(4001L);
        assertThat(saved.getFailCode()).isEqualTo("CHANNEL_EXCEPTION");
        assertThat(saved.getFailMessage()).isEqualTo("打款查单调用异常");
        assertThat(saved.getFailMessage())
                .doesNotContain("6225880112349876")
                .doesNotContain("wx_secret_999")
                .doesNotContain("张三丰");
        assertThat(logAppender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("PAYOUT_QUERY_EXCEPTION");
            assertThat(event.getFormattedMessage())
                    .doesNotContain("6225880112349876")
                    .doesNotContain("wx_secret_999")
                    .doesNotContain("张三丰");
        });
    }

    @Test
    void reconcileSingleCandidateExceptionLogsOnlyErrorTypeWithoutPiiLeak() {
        when(payoutOrderMapper.selectDueForQuery(any(), any(), anyInt())).thenReturn(List.of(
                new PayoutOrderMapper.PayoutQueryCandidate(5001L, TENANT_ID)));
        when(payoutOrderMapper.selectOne(any()))
                .thenThrow(new RuntimeException("upstream rejected card=6225880112349876 openId=wx_secret_999 name=张三丰"));

        int processed = service.queryAndReconcileDuePayouts(10);

        assertThat(processed).isZero();
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(logAppender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("PAYOUT_QUERY_RECONCILE_ERROR");
            assertThat(event.getFormattedMessage())
                    .doesNotContain("message=")
                    .doesNotContain("6225880112349876")
                    .doesNotContain("wx_secret_999")
                    .doesNotContain("张三丰");
        });
    }

    @Test
    void retryFailedPayoutIncrementsAttemptNoToTwoAndConvergesToPaid() {
        storedWithdrawal.setStatus(WithdrawalStatus.PAY_FAILED);
        PayoutOrderEntity firstAttempt = payoutOrder(TENANT_ID, 999L, "PO-1", WITHDRAWAL_ID, 1,
                PayoutOrderStatus.PAY_FAILED, BASE_TIME.minusMinutes(10));
        storedPayouts.put(firstAttempt.getId(), firstAttempt);

        when(payoutChannelPort.submitPayout(any(PayoutSubmitCommand.class)))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.SUCCESS, "CH-RETRY-2", null, null));

        PayoutExecutionResult result = service.retryFailedPayout(TENANT_ID, WITHDRAWAL_ID, OPERATOR_ID);

        assertThat(result.attemptNo()).isEqualTo(2);
        assertThat(result.payoutOrderId()).isNotEqualTo(999L);
        assertThat(result.payoutStatus()).isEqualTo(PayoutOrderStatus.PAID);
        assertThat(result.withdrawalStatus()).isEqualTo(WithdrawalStatus.PAID);
        assertThat(result.channelTradeNo()).isEqualTo("CH-RETRY-2");
        assertThat(storedAccount.getPendingWithdrawAmount()).isZero();
        assertThat(insertedLedgerEntries).hasSize(1);
    }

    @Test
    void invalidWithdrawalStatesThrow42215OnExecuteAndRetry() {
        for (WithdrawalStatus status : List.of(
                WithdrawalStatus.PENDING_REVIEW, WithdrawalStatus.PAID,
                WithdrawalStatus.PAYING, WithdrawalStatus.PAY_FAILED,
                WithdrawalStatus.REJECTED, WithdrawalStatus.TERMINATED)) {
            storedWithdrawal.setStatus(status);
            assertBusinessError(() -> service.executeApprovedPayout(TENANT_ID, WITHDRAWAL_ID),
                    ErrorCode.WITHDRAWAL_STATE_INVALID);
        }
        for (WithdrawalStatus status : List.of(
                WithdrawalStatus.PENDING_REVIEW, WithdrawalStatus.APPROVED,
                WithdrawalStatus.PAYING, WithdrawalStatus.PAID,
                WithdrawalStatus.REJECTED, WithdrawalStatus.TERMINATED)) {
            storedWithdrawal.setStatus(status);
            assertBusinessError(() -> service.retryFailedPayout(TENANT_ID, WITHDRAWAL_ID, OPERATOR_ID),
                    ErrorCode.WITHDRAWAL_STATE_INVALID);
        }
        verify(payoutChannelPort, never()).submitPayout(any());
        verify(payoutOrderMapper, never()).insert(any(PayoutOrderEntity.class));
    }

    @Test
    void missingWithdrawalThrows404OnExecuteAndRetry() {
        storedWithdrawal = null;

        assertBusinessError(() -> service.executeApprovedPayout(TENANT_ID, WITHDRAWAL_ID), ErrorCode.NOT_FOUND);
        assertBusinessError(() -> service.retryFailedPayout(TENANT_ID, WITHDRAWAL_ID, OPERATOR_ID), ErrorCode.NOT_FOUND);
        verify(payoutChannelPort, never()).submitPayout(any());
    }

    @Test
    void optimisticLockConflictOnSuccessThrows409AndDoesNotInsertLedger() {
        PayoutOrderEntity order = payoutOrder(TENANT_ID, 1001L, "PO-1", WITHDRAWAL_ID, 1,
                PayoutOrderStatus.PAYING, BASE_TIME.minusMinutes(5));
        storedPayouts.put(order.getId(), order);
        storedWithdrawal.setStatus(WithdrawalStatus.PAYING);
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenReturn(0);

        assertBusinessError(() -> service.applyPayoutOutcome(
                        TENANT_ID, 1001L, PayoutChannelOutcome.SUCCESS, "CH-1", null, null, BASE_TIME),
                ErrorCode.CONFLICT);
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
    }

    @Test
    void terminalPayoutOutcomeReplayIsIdempotentAndDoesNotDoubleDeduct() {
        PayoutOrderEntity paidOrder = payoutOrder(TENANT_ID, 1001L, "PO-1", WITHDRAWAL_ID, 1,
                PayoutOrderStatus.PAID, BASE_TIME.minusMinutes(5));
        paidOrder.setChannelTradeNo("CH-ORIG");
        storedPayouts.put(paidOrder.getId(), paidOrder);
        storedWithdrawal.setStatus(WithdrawalStatus.PAID);

        PayoutExecutionResult replay = service.applyPayoutOutcome(
                TENANT_ID, 1001L, PayoutChannelOutcome.SUCCESS, "CH-DUP", null, null, BASE_TIME);

        assertThat(replay.payoutStatus()).isEqualTo(PayoutOrderStatus.PAID);
        assertThat(replay.channelTradeNo()).isEqualTo("CH-ORIG");
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        assertThat(txTemplate.executionCount).isZero();
    }

    @Test
    void backoffScheduleFollows1m2m5m15m30m60mCapAndLogsAlertAfter24hWithoutRefunding() {
        PayoutOrderEntity order = payoutOrder(TENANT_ID, 1001L, "PO-BACKOFF", WITHDRAWAL_ID, 1,
                PayoutOrderStatus.INIT, BASE_TIME);
        storedPayouts.put(order.getId(), order);
        storedWithdrawal.setStatus(WithdrawalStatus.PAYING);

        long[] expectedMinutes = {1L, 2L, 5L, 15L, 30L, 60L, 60L};
        LocalDateTime cursor = BASE_TIME;
        for (long expectedDelay : expectedMinutes) {
            PayoutExecutionResult res = service.applyPayoutOutcome(
                    TENANT_ID, 1001L, PayoutChannelOutcome.UNKNOWN, null, "PENDING", "处理中", cursor);
            assertThat(res.payoutStatus()).isEqualTo(PayoutOrderStatus.PAYING);
            assertThat(res.withdrawalStatus()).isEqualTo(WithdrawalStatus.PAYING);
            assertThat(storedPayouts.get(1001L).getNextQueryAt()).isEqualTo(cursor.plusMinutes(expectedDelay));
            cursor = cursor.plusMinutes(expectedDelay);
        }

        LocalDateTime after24h = BASE_TIME.plusHours(24).plusMinutes(5);
        PayoutExecutionResult stuckRes = service.applyPayoutOutcome(
                TENANT_ID, 1001L, PayoutChannelOutcome.UNKNOWN, null, "STILL_PENDING", "仍处理中", after24h);

        assertThat(stuckRes.payoutStatus()).isEqualTo(PayoutOrderStatus.PAYING);
        assertThat(stuckRes.withdrawalStatus()).isEqualTo(WithdrawalStatus.PAYING);
        assertThat(storedPayouts.get(1001L).getNextQueryAt()).isEqualTo(after24h.plusMinutes(60));
        assertThat(storedAccount.getPendingWithdrawAmount()).isEqualTo(3000L);
        assertThat(storedAccount.getWithdrawableAmount()).isEqualTo(2000L);
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntryEntity.class));
        assertThat(logAppender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("PAYOUT_QUERY_STUCK_24H")
                    .contains("payoutNo=PO-BACKOFF");
        });
    }

    @Test
    void queryAndReconcileDuePayoutsCoversPayingAndStaleInitMultiTenantContextIsolationAndOutsideTx() {
        PayoutOrderEntity payingTenantA = payoutOrder(TENANT_ID, 2001L, "PO-A-PAYING", 501L, 1,
                PayoutOrderStatus.PAYING, BASE_TIME.minusMinutes(10));
        PayoutOrderEntity staleInitTenantB = payoutOrder(TENANT_B_ID, 2002L, "PO-B-INIT", 502L, 1,
                PayoutOrderStatus.INIT, BASE_TIME.minusMinutes(3));

        WithdrawalRequestEntity wdA = approvedWithdrawal(TENANT_ID, 501L, "WD-A", 1000L, 0L, 1000L);
        wdA.setStatus(WithdrawalStatus.PAYING);
        WithdrawalRequestEntity wdB = approvedWithdrawal(TENANT_B_ID, 502L, "WD-B", 2000L, 0L, 2000L);
        wdB.setStatus(WithdrawalStatus.PAYING);

        SettlementAccountEntity acctA = account(TENANT_ID, DISTRIBUTOR_ID, 500L, 1000L);
        SettlementAccountEntity acctB = account(TENANT_B_ID, DISTRIBUTOR_ID, 800L, 2000L);

        when(payoutOrderMapper.selectDueForQuery(eq(BASE_TIME), eq(BASE_TIME.minusMinutes(2)), eq(200)))
                .thenReturn(List.of(
                        new PayoutOrderMapper.PayoutQueryCandidate(2001L, TENANT_ID),
                        new PayoutOrderMapper.PayoutQueryCandidate(2002L, TENANT_B_ID)));

        when(payoutOrderMapper.selectOne(any())).thenAnswer(inv -> {
            Long currentTenant = TenantContext.getTenantId();
            if (Long.valueOf(TENANT_ID).equals(currentTenant)) {
                return payingTenantA;
            }
            if (Long.valueOf(TENANT_B_ID).equals(currentTenant)) {
                return staleInitTenantB;
            }
            return null;
        });
        when(withdrawalRequestMapper.selectOne(any())).thenAnswer(inv -> {
            Long currentTenant = TenantContext.getTenantId();
            return Long.valueOf(TENANT_ID).equals(currentTenant) ? wdA : wdB;
        });
        when(accountMapper.selectOne(any())).thenAnswer(inv -> {
            Long currentTenant = TenantContext.getTenantId();
            return Long.valueOf(TENANT_ID).equals(currentTenant) ? acctA : acctB;
        });

        List<Long> observedTenantsDuringQuery = new ArrayList<>();
        List<Boolean> observedInTxDuringQuery = new ArrayList<>();
        when(payoutChannelPort.queryPayout(anyLong(), anyString(), any(PayoutChannel.class))).thenAnswer(inv -> {
            observedTenantsDuringQuery.add(TenantContext.getTenantId());
            observedInTxDuringQuery.add(txTemplate.inTransaction);
            String payoutNo = inv.getArgument(1);
            if ("PO-A-PAYING".equals(payoutNo)) {
                return new PayoutQueryResult(PayoutChannelOutcome.SUCCESS, "CH-A-OK", null, null);
            }
            return new PayoutQueryResult(PayoutChannelOutcome.FAILED, null, "BANK_ERR", "银行拒付");
        });

        int processed = service.queryAndReconcileDuePayouts(500);

        assertThat(processed).isEqualTo(2);
        assertThat(observedTenantsDuringQuery).containsExactly(TENANT_ID, TENANT_B_ID);
        assertThat(observedInTxDuringQuery).containsExactly(false, false);
        assertThat(TenantContext.getTenantId()).isNull();

        assertThat(payingTenantA.getStatus()).isEqualTo(PayoutOrderStatus.PAID);
        assertThat(payingTenantA.getPaidAt()).isEqualTo(BASE_TIME);
        assertThat(wdA.getStatus()).isEqualTo(WithdrawalStatus.PAID);
        assertThat(wdA.getPaidAt()).isEqualTo(BASE_TIME);
        assertThat(acctA.getPendingWithdrawAmount()).isZero();
        assertThat(insertedLedgerEntries).hasSize(1);
        assertThat(insertedLedgerEntries.get(0).getTenantId()).isEqualTo(TENANT_ID);

        assertThat(staleInitTenantB.getStatus()).isEqualTo(PayoutOrderStatus.PAY_FAILED);
        assertThat(staleInitTenantB.getFailedAt()).isEqualTo(BASE_TIME);
        assertThat(wdB.getStatus()).isEqualTo(WithdrawalStatus.PAY_FAILED);
        assertThat(acctB.getPendingWithdrawAmount()).isEqualTo(2000L);
    }

    @Test
    void queryAndReconcileIsolatesSingleCandidateFailureAndCleansTenantContext() {
        PayoutOrderEntity badOrder = payoutOrder(TENANT_ID, 3001L, "PO-BAD", 601L, 1,
                PayoutOrderStatus.PAYING, BASE_TIME.minusMinutes(5));
        PayoutOrderEntity goodOrder = payoutOrder(TENANT_B_ID, 3002L, "PO-GOOD", 602L, 1,
                PayoutOrderStatus.PAYING, BASE_TIME.minusMinutes(5));
        WithdrawalRequestEntity wdB = approvedWithdrawal(TENANT_B_ID, 602L, "WD-GOOD", 1500L, 0L, 1500L);
        wdB.setStatus(WithdrawalStatus.PAYING);
        SettlementAccountEntity acctB = account(TENANT_B_ID, DISTRIBUTOR_ID, 100L, 1500L);

        when(payoutOrderMapper.selectDueForQuery(any(), any(), anyInt())).thenReturn(List.of(
                new PayoutOrderMapper.PayoutQueryCandidate(3001L, TENANT_ID),
                new PayoutOrderMapper.PayoutQueryCandidate(3002L, TENANT_B_ID)));
        when(payoutOrderMapper.selectOne(any())).thenAnswer(inv -> {
            if (Long.valueOf(TENANT_ID).equals(TenantContext.getTenantId())) {
                return badOrder;
            }
            return goodOrder;
        });
        when(withdrawalRequestMapper.selectOne(any())).thenAnswer(inv -> {
            if (Long.valueOf(TENANT_ID).equals(TenantContext.getTenantId())) {
                return null;
            }
            return wdB;
        });
        when(accountMapper.selectOne(any())).thenReturn(acctB);
        when(payoutChannelPort.queryPayout(anyLong(), anyString(), any(PayoutChannel.class)))
                .thenReturn(new PayoutQueryResult(PayoutChannelOutcome.SUCCESS, "CH-GOOD", null, null));

        int processed = service.queryAndReconcileDuePayouts(10);

        assertThat(processed).isEqualTo(1);
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(goodOrder.getStatus()).isEqualTo(PayoutOrderStatus.PAID);
        assertThat(wdB.getStatus()).isEqualTo(WithdrawalStatus.PAID);
        assertThat(acctB.getPendingWithdrawAmount()).isZero();
    }

    private WithdrawalRequestEntity approvedWithdrawal(long tenantId, long id, String withdrawNo,
                                                       long applyAmount, long feeAmount, long actualAmount) {
        PayeeInfo raw = new PayeeInfo(null, null, "招商银行", "6225880012348899", null, "张三丰");
        EncodedPayeeInfo encoded = payeeInfoCodec.validateAndEncode(PayoutChannel.BANK, raw);
        WithdrawalRequestEntity entity = new WithdrawalRequestEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setWithdrawNo(withdrawNo);
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setAccountId(100L);
        entity.setApplyAmount(applyAmount);
        entity.setFeeAmount(feeAmount);
        entity.setActualAmount(actualAmount);
        entity.setPayoutChannel(PayoutChannel.BANK);
        entity.setPayeeInfoEncrypted(encoded.encrypted());
        entity.setPayeeInfoMasked(encoded.masked());
        entity.setStatus(WithdrawalStatus.APPROVED);
        return entity;
    }

    private static SettlementAccountEntity account(long tenantId, long distributorId, long withdrawable, long pending) {
        SettlementAccountEntity account = new SettlementAccountEntity();
        account.setId(100L);
        account.setTenantId(tenantId);
        account.setDistributorId(distributorId);
        account.setFrozenAmount(0L);
        account.setWithdrawableAmount(withdrawable);
        account.setPendingWithdrawAmount(pending);
        account.setArrearsAmount(0L);
        account.setVersion(0);
        account.setStatus(SettlementAccountStatus.NORMAL);
        return account;
    }

    private static PayoutOrderEntity payoutOrder(long tenantId, long id, String payoutNo, long withdrawalId,
                                                 int attemptNo, PayoutOrderStatus status, LocalDateTime createdAt) {
        PayoutOrderEntity entity = new PayoutOrderEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setPayoutNo(payoutNo);
        entity.setWithdrawalId(withdrawalId);
        entity.setAttemptNo(attemptNo);
        entity.setPayoutChannel(PayoutChannel.BANK);
        entity.setAmount(2985L);
        entity.setStatus(status);
        entity.setCreatedAt(createdAt);
        return entity;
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

    private static final class TrackingTransactionTemplate extends TransactionTemplate {
        boolean inTransaction;
        int executionCount;

        TrackingTransactionTemplate(PlatformTransactionManager transactionManager) {
            super(transactionManager);
        }

        @Override
        public <T> T execute(TransactionCallback<T> action) {
            executionCount++;
            inTransaction = true;
            try {
                return super.execute(action);
            } finally {
                inTransaction = false;
            }
        }
    }

    private static final class FakeTxManager implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
        }

        @Override
        public void rollback(TransactionStatus status) {
        }
    }

    private static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
