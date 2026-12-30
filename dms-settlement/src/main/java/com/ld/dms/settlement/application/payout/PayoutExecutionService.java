package com.ld.dms.settlement.application.payout;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.settlement.api.PayoutChannelOutcome;
import com.ld.dms.settlement.api.PayoutChannelPort;
import com.ld.dms.settlement.api.PayoutQueryResult;
import com.ld.dms.settlement.api.PayoutSubmitCommand;
import com.ld.dms.settlement.api.PayoutSubmitResult;
import com.ld.dms.settlement.application.account.SettlementAccountLockHelper;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayeeInfoCodec;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 两阶段非事务打款编排与超时/滞留 INIT 查单收敛服务。
 * 严格禁止在任何数据库事务或账户分布式锁内同步调用 {@link PayoutChannelPort}。
 */
@Service
public class PayoutExecutionService {

    private static final Logger log = LoggerFactory.getLogger(PayoutExecutionService.class);

    static final int DEFAULT_BATCH_SIZE = 200;
    static final int MAX_BATCH_SIZE = 200;
    static final long INIT_STALE_MINUTES = 2L;
    static final long STUCK_ALERT_HOURS = 24L;
    static final long[] BACKOFF_MINUTES = {1L, 2L, 5L, 15L, 30L, 60L};

    private static final String BACKOFF_STEP_FIELD = "queryBackoffStep";
    private static final int MAX_TRADE_NO_LENGTH = 128;
    private static final int MAX_FAIL_CODE_LENGTH = 64;
    private static final int MAX_FAIL_MESSAGE_LENGTH = 512;

    private final SettlementAccountLockHelper accountLockHelper;
    private final SettlementAccountMapper accountMapper;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final WithdrawalRequestMapper withdrawalRequestMapper;
    private final PayoutOrderMapper payoutOrderMapper;
    private final PayoutChannelPort payoutChannelPort;
    private final PayeeInfoCodec payeeInfoCodec;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    @Autowired
    public PayoutExecutionService(SettlementAccountLockHelper accountLockHelper,
                                  SettlementAccountMapper accountMapper,
                                  LedgerEntryMapper ledgerEntryMapper,
                                  WithdrawalRequestMapper withdrawalRequestMapper,
                                  PayoutOrderMapper payoutOrderMapper,
                                  PayoutChannelPort payoutChannelPort,
                                  PayeeInfoCodec payeeInfoCodec,
                                  ObjectMapper objectMapper,
                                  PlatformTransactionManager transactionManager) {
        this(accountLockHelper, accountMapper, ledgerEntryMapper, withdrawalRequestMapper,
                payoutOrderMapper, payoutChannelPort, payeeInfoCodec, objectMapper,
                new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager")),
                Clock.systemDefaultZone());
    }

    PayoutExecutionService(SettlementAccountLockHelper accountLockHelper,
                           SettlementAccountMapper accountMapper,
                           LedgerEntryMapper ledgerEntryMapper,
                           WithdrawalRequestMapper withdrawalRequestMapper,
                           PayoutOrderMapper payoutOrderMapper,
                           PayoutChannelPort payoutChannelPort,
                           PayeeInfoCodec payeeInfoCodec,
                           ObjectMapper objectMapper,
                           TransactionTemplate transactionTemplate,
                           Clock clock) {
        this.accountLockHelper = Objects.requireNonNull(accountLockHelper, "accountLockHelper");
        this.accountMapper = Objects.requireNonNull(accountMapper, "accountMapper");
        this.ledgerEntryMapper = Objects.requireNonNull(ledgerEntryMapper, "ledgerEntryMapper");
        this.withdrawalRequestMapper = Objects.requireNonNull(withdrawalRequestMapper, "withdrawalRequestMapper");
        this.payoutOrderMapper = Objects.requireNonNull(payoutOrderMapper, "payoutOrderMapper");
        this.payoutChannelPort = Objects.requireNonNull(payoutChannelPort, "payoutChannelPort");
        this.payeeInfoCodec = Objects.requireNonNull(payeeInfoCodec, "payeeInfoCodec");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.transactionTemplate = Objects.requireNonNull(transactionTemplate, "transactionTemplate");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * 对已审批通过（APPROVED）的提现单执行两阶段非事务打款编排。
     */
    public PayoutExecutionResult executeApprovedPayout(long tenantId, long withdrawalId) {
        return executePayout(tenantId, withdrawalId, WithdrawalStatus.APPROVED, null);
    }

    /**
     * 对打款失败（PAY_FAILED）的提现单按原单递增 attempt_no 重试打款。
     */
    public PayoutExecutionResult retryFailedPayout(long tenantId, long withdrawalId, long operatorId) {
        PayoutExecutionResult result = executePayout(tenantId, withdrawalId, WithdrawalStatus.PAY_FAILED, operatorId);
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, "tenant", tenantId, operatorId, "PAYOUT_RETRY", "PAYOUT_ORDER",
                String.valueOf(result.payoutOrderId()), "SUCCESS", null,
                "withdrawalId=" + withdrawalId + ",payoutNo=" + result.payoutNo()
                        + ",attemptNo=" + result.attemptNo() + ",payoutStatus=" + result.payoutStatus()));
        return result;
    }

    /**
     * 阶段 3 短事务回写三态（SUCCESS / FAILED / UNKNOWN），具备终态幂等保护。
     */
    public PayoutExecutionResult applyPayoutOutcome(long tenantId,
                                                    long payoutOrderId,
                                                    PayoutChannelOutcome outcome,
                                                    String channelTradeNo,
                                                    String failCode,
                                                    String failMessage,
                                                    LocalDateTime now) {
        LocalDateTime effectiveNow = now != null ? now : LocalDateTime.now(clock);
        PayoutChannelOutcome effectiveOutcome = outcome != null ? outcome : PayoutChannelOutcome.UNKNOWN;

        PayoutAndWithdrawal preloaded = TenantContext.runInTenant(tenantId, () -> loadPayoutAndWithdrawal(tenantId, payoutOrderId));
        if (isTerminal(preloaded.payoutOrder().getStatus())) {
            return toResult(preloaded.payoutOrder(), preloaded.withdrawal());
        }

        long distributorId = preloaded.withdrawal().getDistributorId();
        return accountLockHelper.executeWithAccountLock(tenantId, distributorId, () ->
                TenantContext.runInTenant(tenantId, () -> transactionTemplate.execute(status -> {
                    PayoutAndWithdrawal locked = loadPayoutAndWithdrawal(tenantId, payoutOrderId);
                    PayoutOrderEntity payoutOrder = locked.payoutOrder();
                    WithdrawalRequestEntity withdrawal = locked.withdrawal();
                    if (isTerminal(payoutOrder.getStatus())) {
                        return toResult(payoutOrder, withdrawal);
                    }
                    return switch (effectiveOutcome) {
                        case SUCCESS -> applySuccess(tenantId, payoutOrder, withdrawal, channelTradeNo, effectiveNow);
                        case FAILED -> applyFailed(tenantId, payoutOrder, withdrawal, channelTradeNo, failCode, failMessage, effectiveNow);
                        case UNKNOWN -> applyUnknown(payoutOrder, withdrawal, channelTradeNo, failCode, failMessage, effectiveNow);
                    };
                })));
    }

    /**
     * 跨租户扫描到期 PAYING 与滞留 INIT 打款单，在无事务下向渠道查单并在短事务内收敛。
     */
    public int queryAndReconcileDuePayouts(int batchSize) {
        int limit = batchSize <= 0 ? DEFAULT_BATCH_SIZE : Math.min(batchSize, MAX_BATCH_SIZE);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime staleBefore = now.minusMinutes(INIT_STALE_MINUTES);
        List<PayoutOrderMapper.PayoutQueryCandidate> candidates =
                payoutOrderMapper.selectDueForQuery(now, staleBefore, limit);
        if (candidates == null || candidates.isEmpty()) {
            return 0;
        }
        int processed = 0;
        for (PayoutOrderMapper.PayoutQueryCandidate candidate : candidates) {
            if (candidate == null || candidate.id() == null || candidate.tenantId() == null) {
                continue;
            }
            long tenantId = candidate.tenantId();
            long payoutOrderId = candidate.id();
            try {
                TenantContext.setTenantId(tenantId);
                try {
                    reconcileSingleCandidate(tenantId, payoutOrderId);
                    processed++;
                } finally {
                    TenantContext.clear();
                }
            } catch (RuntimeException ex) {
                log.warn("PAYOUT_QUERY_RECONCILE_ERROR tenantId={} payoutOrderId={} errorType={}",
                        tenantId, payoutOrderId, ex.getClass().getSimpleName());
            }
        }
        return processed;
    }

    private PayoutExecutionResult executePayout(long tenantId,
                                                long withdrawalId,
                                                WithdrawalStatus expectedStatus,
                                                Long operatorId) {
        WithdrawalRequestEntity initial = TenantContext.runInTenant(tenantId, () -> requireWithdrawal(tenantId, withdrawalId));
        PreparedPayout prepared = accountLockHelper.executeWithAccountLock(tenantId, initial.getDistributorId(), () ->
                TenantContext.runInTenant(tenantId, () -> transactionTemplate.execute(status ->
                        prepareInitPayout(tenantId, withdrawalId, expectedStatus, operatorId))));

        PayoutSubmitResult submitResult = invokeSubmitOutsideTx(tenantId, withdrawalId, prepared);
        return applyPayoutOutcome(
                tenantId,
                prepared.payoutOrderId(),
                submitResult.outcome(),
                submitResult.channelTradeNo(),
                submitResult.failCode(),
                submitResult.failMessage(),
                LocalDateTime.now(clock));
    }

    private PreparedPayout prepareInitPayout(long tenantId,
                                             long withdrawalId,
                                             WithdrawalStatus expectedStatus,
                                             Long operatorId) {
        WithdrawalRequestEntity current = requireWithdrawal(tenantId, withdrawalId);
        if (current.getStatus() != expectedStatus) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_STATE_INVALID);
        }
        current.setStatus(WithdrawalStatus.PAYING);
        withdrawalRequestMapper.updateById(current);

        int nextAttemptNo = resolveNextAttemptNo(tenantId, withdrawalId);
        String payoutNo = "PO" + IdWorker.getId();
        PayoutOrderEntity payoutOrder = new PayoutOrderEntity();
        payoutOrder.setTenantId(tenantId);
        payoutOrder.setPayoutNo(payoutNo);
        payoutOrder.setWithdrawalId(current.getId());
        payoutOrder.setAttemptNo(nextAttemptNo);
        payoutOrder.setPayoutChannel(current.getPayoutChannel());
        payoutOrder.setAmount(current.getActualAmount());
        payoutOrder.setStatus(PayoutOrderStatus.INIT);
        payoutOrder.setCreatedAt(LocalDateTime.now(clock));
        payoutOrderMapper.insert(payoutOrder);

        PayeeInfo payeeInfo = payeeInfoCodec.decrypt(current.getPayeeInfoEncrypted());
        String payeeJson = serializePayeeInfo(payeeInfo);
        PayoutSubmitCommand submitCommand = new PayoutSubmitCommand(
                tenantId,
                payoutNo,
                current.getPayoutChannel(),
                current.getActualAmount(),
                payeeJson);
        if (operatorId != null) {
            log.info("PAYOUT_RETRY_PREPARED tenantId={} withdrawalId={} payoutOrderId={} payoutNo={} attemptNo={} operatorId={}",
                    tenantId, withdrawalId, payoutOrder.getId(), payoutNo, nextAttemptNo, operatorId);
        }
        return new PreparedPayout(payoutOrder.getId(), payoutNo, submitCommand);
    }

    private PayoutSubmitResult invokeSubmitOutsideTx(long tenantId, long withdrawalId, PreparedPayout prepared) {
        try {
            PayoutSubmitResult result = payoutChannelPort.submitPayout(prepared.submitCommand());
            if (result == null || result.outcome() == null) {
                log.warn("PAYOUT_SUBMIT_EMPTY_RESPONSE tenantId={} withdrawalId={} payoutOrderId={} payoutNo={}",
                        tenantId, withdrawalId, prepared.payoutOrderId(), prepared.payoutNo());
                return new PayoutSubmitResult(PayoutChannelOutcome.UNKNOWN, null,
                        "CHANNEL_EMPTY_RESPONSE", "打款通道返回空结果");
            }
            return result;
        } catch (RuntimeException ex) {
            log.warn("PAYOUT_SUBMIT_EXCEPTION tenantId={} withdrawalId={} payoutOrderId={} payoutNo={} errorType={}",
                    tenantId, withdrawalId, prepared.payoutOrderId(), prepared.payoutNo(), ex.getClass().getSimpleName());
            return new PayoutSubmitResult(PayoutChannelOutcome.UNKNOWN, null,
                    "CHANNEL_EXCEPTION", "打款通道调用异常");
        }
    }

    private void reconcileSingleCandidate(long tenantId, long payoutOrderId) {
        PayoutOrderEntity payoutOrder = findPayoutOrder(tenantId, payoutOrderId);
        if (payoutOrder == null || isTerminal(payoutOrder.getStatus())) {
            return;
        }
        PayoutQueryResult queryResult = invokeQueryOutsideTx(tenantId, payoutOrder);
        applyPayoutOutcome(
                tenantId,
                payoutOrderId,
                queryResult.outcome(),
                queryResult.channelTradeNo(),
                queryResult.failCode(),
                queryResult.failMessage(),
                LocalDateTime.now(clock));
    }

    private PayoutQueryResult invokeQueryOutsideTx(long tenantId, PayoutOrderEntity payoutOrder) {
        try {
            PayoutQueryResult result = payoutChannelPort.queryPayout(
                    tenantId, payoutOrder.getPayoutNo(), payoutOrder.getPayoutChannel());
            if (result == null || result.outcome() == null) {
                log.warn("PAYOUT_QUERY_EMPTY_RESPONSE tenantId={} payoutOrderId={} payoutNo={}",
                        tenantId, payoutOrder.getId(), payoutOrder.getPayoutNo());
                return new PayoutQueryResult(PayoutChannelOutcome.UNKNOWN, null,
                        "CHANNEL_EMPTY_RESPONSE", "打款查单返回空结果");
            }
            return result;
        } catch (RuntimeException ex) {
            log.warn("PAYOUT_QUERY_EXCEPTION tenantId={} payoutOrderId={} payoutNo={} errorType={}",
                    tenantId, payoutOrder.getId(), payoutOrder.getPayoutNo(), ex.getClass().getSimpleName());
            return new PayoutQueryResult(PayoutChannelOutcome.UNKNOWN, null,
                    "CHANNEL_EXCEPTION", "打款查单调用异常");
        }
    }

    private PayoutExecutionResult applySuccess(long tenantId,
                                               PayoutOrderEntity payoutOrder,
                                               WithdrawalRequestEntity withdrawal,
                                               String channelTradeNo,
                                               LocalDateTime now) {
        payoutOrder.setStatus(PayoutOrderStatus.PAID);
        payoutOrder.setChannelTradeNo(truncate(channelTradeNo, MAX_TRADE_NO_LENGTH));
        payoutOrder.setFailCode(null);
        payoutOrder.setFailMessage(null);
        payoutOrder.setPaidAt(now);
        payoutOrder.setNextQueryAt(null);
        payoutOrderMapper.update(payoutOrder, new LambdaUpdateWrapper<PayoutOrderEntity>()
                .eq(PayoutOrderEntity::getTenantId, tenantId)
                .eq(PayoutOrderEntity::getId, payoutOrder.getId())
                .set(PayoutOrderEntity::getNextQueryAt, null)
                .set(PayoutOrderEntity::getFailCode, null)
                .set(PayoutOrderEntity::getFailMessage, null));

        withdrawal.setStatus(WithdrawalStatus.PAID);
        withdrawal.setPaidAt(now);
        withdrawalRequestMapper.updateById(withdrawal);

        settlePendingWithdrawBalance(tenantId, withdrawal);
        return toResult(payoutOrder, withdrawal);
    }

    private void settlePendingWithdrawBalance(long tenantId, WithdrawalRequestEntity withdrawal) {
        String idempotencyKey = "WITHDRAW_SUCCESS:" + withdrawal.getWithdrawNo() + ":"
                + SettlementBucket.PENDING_WITHDRAW.name();
        Long existingCount = ledgerEntryMapper.selectCount(new LambdaQueryWrapper<LedgerEntryEntity>()
                .eq(LedgerEntryEntity::getTenantId, tenantId)
                .eq(LedgerEntryEntity::getIdempotencyKey, idempotencyKey));
        if (existingCount != null && existingCount > 0) {
            return;
        }

        SettlementAccountEntity account = accountMapper.selectOne(new LambdaQueryWrapper<SettlementAccountEntity>()
                .eq(SettlementAccountEntity::getTenantId, tenantId)
                .eq(SettlementAccountEntity::getDistributorId, withdrawal.getDistributorId()));
        if (account == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "结算账户不存在");
        }
        long pendingBefore = zeroIfNull(account.getPendingWithdrawAmount());
        long applyAmount = withdrawal.getApplyAmount();
        if (pendingBefore < applyAmount) {
            throw new BusinessException(ErrorCode.CONFLICT, "待打款余额不足以核销");
        }
        long pendingAfter = pendingBefore - applyAmount;
        account.setPendingWithdrawAmount(pendingAfter);
        accountLockHelper.assertOptimisticUpdateSucceeded(accountMapper.updateById(account));

        LedgerEntryEntity entry = new LedgerEntryEntity();
        entry.setTenantId(tenantId);
        entry.setAccountId(account.getId());
        entry.setDistributorId(withdrawal.getDistributorId());
        entry.setIdempotencyKey(idempotencyKey);
        entry.setBizType(LedgerBizType.WITHDRAW_SUCCESS);
        entry.setBizNo(withdrawal.getWithdrawNo());
        entry.setBucket(SettlementBucket.PENDING_WITHDRAW);
        entry.setDeltaAmount(-applyAmount);
        entry.setBalanceBefore(pendingBefore);
        entry.setBalanceAfter(pendingAfter);
        ledgerEntryMapper.insert(entry);
    }

    private PayoutExecutionResult applyFailed(long tenantId,
                                              PayoutOrderEntity payoutOrder,
                                              WithdrawalRequestEntity withdrawal,
                                              String channelTradeNo,
                                              String failCode,
                                              String failMessage,
                                              LocalDateTime now) {
        payoutOrder.setStatus(PayoutOrderStatus.PAY_FAILED);
        if (channelTradeNo != null && !channelTradeNo.isBlank()) {
            payoutOrder.setChannelTradeNo(truncate(channelTradeNo, MAX_TRADE_NO_LENGTH));
        }
        payoutOrder.setFailCode(truncate(failCode, MAX_FAIL_CODE_LENGTH));
        payoutOrder.setFailMessage(truncate(failMessage, MAX_FAIL_MESSAGE_LENGTH));
        payoutOrder.setFailedAt(now);
        payoutOrder.setNextQueryAt(null);
        payoutOrderMapper.update(payoutOrder, new LambdaUpdateWrapper<PayoutOrderEntity>()
                .eq(PayoutOrderEntity::getTenantId, tenantId)
                .eq(PayoutOrderEntity::getId, payoutOrder.getId())
                .set(PayoutOrderEntity::getNextQueryAt, null));

        withdrawal.setStatus(WithdrawalStatus.PAY_FAILED);
        withdrawalRequestMapper.updateById(withdrawal);
        return toResult(payoutOrder, withdrawal);
    }

    private PayoutExecutionResult applyUnknown(PayoutOrderEntity payoutOrder,
                                               WithdrawalRequestEntity withdrawal,
                                               String channelTradeNo,
                                               String failCode,
                                               String failMessage,
                                               LocalDateTime now) {
        int currentStep = readBackoffStep(payoutOrder.getExtraJson());
        long delayMinutes = BACKOFF_MINUTES[Math.min(currentStep, BACKOFF_MINUTES.length - 1)];

        payoutOrder.setStatus(PayoutOrderStatus.PAYING);
        if (channelTradeNo != null && !channelTradeNo.isBlank()) {
            payoutOrder.setChannelTradeNo(truncate(channelTradeNo, MAX_TRADE_NO_LENGTH));
        }
        payoutOrder.setFailCode(truncate(failCode, MAX_FAIL_CODE_LENGTH));
        payoutOrder.setFailMessage(truncate(failMessage, MAX_FAIL_MESSAGE_LENGTH));
        payoutOrder.setNextQueryAt(now.plusMinutes(delayMinutes));
        payoutOrder.setExtraJson(writeBackoffStep(payoutOrder.getExtraJson(), currentStep + 1));
        payoutOrderMapper.updateById(payoutOrder);

        if (withdrawal.getStatus() != WithdrawalStatus.PAYING) {
            withdrawal.setStatus(WithdrawalStatus.PAYING);
            withdrawalRequestMapper.updateById(withdrawal);
        }

        if (payoutOrder.getCreatedAt() != null
                && !payoutOrder.getCreatedAt().plusHours(STUCK_ALERT_HOURS).isAfter(now)) {
            long elapsedMinutes = Duration.between(payoutOrder.getCreatedAt(), now).toMinutes();
            log.warn("PAYOUT_QUERY_STUCK_24H tenantId={} withdrawalId={} payoutOrderId={} payoutNo={} attemptNo={} elapsedMinutes={}",
                    payoutOrder.getTenantId(), withdrawal.getId(), payoutOrder.getId(),
                    payoutOrder.getPayoutNo(), payoutOrder.getAttemptNo(), elapsedMinutes);
        }
        return toResult(payoutOrder, withdrawal);
    }

    private int resolveNextAttemptNo(long tenantId, long withdrawalId) {
        List<PayoutOrderEntity> existing = payoutOrderMapper.selectList(
                new LambdaQueryWrapper<PayoutOrderEntity>()
                        .eq(PayoutOrderEntity::getTenantId, tenantId)
                        .eq(PayoutOrderEntity::getWithdrawalId, withdrawalId));
        if (existing == null || existing.isEmpty()) {
            return 1;
        }
        int maxAttempt = 0;
        for (PayoutOrderEntity order : existing) {
            if (order != null && order.getAttemptNo() != null && order.getAttemptNo() > maxAttempt) {
                maxAttempt = order.getAttemptNo();
            }
        }
        return maxAttempt + 1;
    }

    private PayoutAndWithdrawal loadPayoutAndWithdrawal(long tenantId, long payoutOrderId) {
        PayoutOrderEntity payoutOrder = findPayoutOrder(tenantId, payoutOrderId);
        if (payoutOrder == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "打款执行单不存在");
        }
        WithdrawalRequestEntity withdrawal = requireWithdrawal(tenantId, payoutOrder.getWithdrawalId());
        return new PayoutAndWithdrawal(payoutOrder, withdrawal);
    }

    private PayoutOrderEntity findPayoutOrder(long tenantId, long payoutOrderId) {
        return payoutOrderMapper.selectOne(new LambdaQueryWrapper<PayoutOrderEntity>()
                .eq(PayoutOrderEntity::getTenantId, tenantId)
                .eq(PayoutOrderEntity::getId, payoutOrderId));
    }

    private WithdrawalRequestEntity requireWithdrawal(long tenantId, long withdrawalId) {
        WithdrawalRequestEntity withdrawal = withdrawalRequestMapper.selectOne(
                new LambdaQueryWrapper<WithdrawalRequestEntity>()
                        .eq(WithdrawalRequestEntity::getTenantId, tenantId)
                        .eq(WithdrawalRequestEntity::getId, withdrawalId));
        if (withdrawal == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "提现申请不存在");
        }
        return withdrawal;
    }

    private String serializePayeeInfo(PayeeInfo payeeInfo) {
        try {
            return objectMapper.writeValueAsString(payeeInfo);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("收款信息序列化失败");
        }
    }

    private int readBackoffStep(String extraJson) {
        if (extraJson == null || extraJson.isBlank()) {
            return 0;
        }
        try {
            JsonNode node = objectMapper.readTree(extraJson);
            JsonNode step = node.get(BACKOFF_STEP_FIELD);
            if (step != null && step.isIntegralNumber()) {
                return Math.max(0, step.asInt());
            }
        } catch (JsonProcessingException ignored) {
            return 0;
        }
        return 0;
    }

    private String writeBackoffStep(String extraJson, int nextStep) {
        ObjectNode root = null;
        if (extraJson != null && !extraJson.isBlank()) {
            try {
                JsonNode parsed = objectMapper.readTree(extraJson);
                if (parsed instanceof ObjectNode objectNode) {
                    root = objectNode;
                }
            } catch (JsonProcessingException ignored) {
                root = null;
            }
        }
        if (root == null) {
            root = objectMapper.createObjectNode();
        }
        root.put(BACKOFF_STEP_FIELD, nextStep);
        try {
            return objectMapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("打款扩展字段序列化失败");
        }
    }

    private static boolean isTerminal(PayoutOrderStatus status) {
        return status == PayoutOrderStatus.PAID || status == PayoutOrderStatus.PAY_FAILED;
    }

    private static long zeroIfNull(Long value) {
        return value == null ? 0L : value;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private static PayoutExecutionResult toResult(PayoutOrderEntity payoutOrder, WithdrawalRequestEntity withdrawal) {
        return new PayoutExecutionResult(
                withdrawal.getId(),
                payoutOrder.getId(),
                payoutOrder.getPayoutNo(),
                payoutOrder.getAttemptNo() == null ? 0 : payoutOrder.getAttemptNo(),
                payoutOrder.getStatus(),
                withdrawal.getStatus(),
                payoutOrder.getChannelTradeNo(),
                payoutOrder.getFailCode(),
                payoutOrder.getFailMessage());
    }

    private record PreparedPayout(long payoutOrderId, String payoutNo, PayoutSubmitCommand submitCommand) {
    }

    private record PayoutAndWithdrawal(PayoutOrderEntity payoutOrder, WithdrawalRequestEntity withdrawal) {
    }
}
