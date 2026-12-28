package com.ld.dms.commission.application.event;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionReversedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.ReversalLedgerItem;
import com.ld.dms.commission.application.event.ReverseOrderRefundedEventInput.ItemAllocationInput;
import com.ld.dms.commission.domain.CommissionReversalCalculator;
import com.ld.dms.commission.domain.CommissionReversalResult;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.ExistingCommissionRecord;
import com.ld.dms.commission.domain.OrderItemRefundableState;
import com.ld.dms.commission.domain.OrderRefundInput;
import com.ld.dms.commission.domain.ReversalLine;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionReversalEntity;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper;
import com.ld.dms.common.money.Money;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 消费 ReverseOrderRefunded：订单锁 + 乱序检测 + 幂等抢占 + 纯领域逆向冲正（不回读 cms_rule）+ 冲正流水落库 + 聚合 CommissionReversed 事件。
 */
@Service
public class ReverseOrderCommissionHandler {

    private static final Logger log = LoggerFactory.getLogger(ReverseOrderCommissionHandler.class);
    private static final CommissionReversalCalculator REVERSAL_CALCULATOR = new CommissionReversalCalculator();

    private final CommissionRecordMapper commissionRecordMapper;
    private final CommissionReversalMapper commissionReversalMapper;
    private final EventConsumeIdempotencyPort eventConsumeIdempotencyPort;
    private final CommissionOutboxSupport commissionOutboxSupport;
    private final CommissionOrderLockSupport commissionOrderLockSupport;
    private final TransactionTemplate transactionTemplate;

    public ReverseOrderCommissionHandler(CommissionRecordMapper commissionRecordMapper,
                                         CommissionReversalMapper commissionReversalMapper,
                                         EventConsumeIdempotencyPort eventConsumeIdempotencyPort,
                                         CommissionOutboxSupport commissionOutboxSupport,
                                         CommissionOrderLockSupport commissionOrderLockSupport,
                                         PlatformTransactionManager transactionManager) {
        this.commissionRecordMapper = Objects.requireNonNull(commissionRecordMapper, "commissionRecordMapper");
        this.commissionReversalMapper = Objects.requireNonNull(commissionReversalMapper, "commissionReversalMapper");
        this.eventConsumeIdempotencyPort = Objects.requireNonNull(eventConsumeIdempotencyPort, "eventConsumeIdempotencyPort");
        this.commissionOutboxSupport = Objects.requireNonNull(commissionOutboxSupport, "commissionOutboxSupport");
        this.commissionOrderLockSupport = Objects.requireNonNull(commissionOrderLockSupport, "commissionOrderLockSupport");
        this.transactionTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
    }

    public void handle(ReverseOrderRefundedEventInput input) {
        Objects.requireNonNull(input, "input");
        TenantContext.runInTenant(input.tenantId(), () -> commissionOrderLockSupport.runWithOrderLock(
                input.tenantId(), input.orderId(),
                () -> transactionTemplate.executeWithoutResult(status -> doHandle(input))));
    }

    private void doHandle(ReverseOrderRefundedEventInput input) {
        long tenantId = input.tenantId();
        long orderId = input.orderId();
        long reverseOrderId = input.reverseOrderId();
        String reverseKey = CommissionEventConstants.reverseRefundedKey(reverseOrderId);
        if (eventConsumeIdempotencyPort.isConsumed(
                tenantId, CommissionEventConstants.GROUP_REVERSE_REFUNDED, reverseKey)) {
            return;
        }
        List<CommissionRecordEntity> records = commissionRecordMapper.selectList(
                new LambdaQueryWrapper<CommissionRecordEntity>()
                        .eq(CommissionRecordEntity::getTenantId, tenantId)
                        .eq(CommissionRecordEntity::getOrderId, orderId));
        if (records == null || records.isEmpty()) {
            handleNoRecords(input, tenantId, orderId, reverseKey);
            return;
        }
        if (!eventConsumeIdempotencyPort.tryAcquire(
                tenantId, CommissionEventConstants.GROUP_REVERSE_REFUNDED, reverseKey)) {
            return;
        }
        CommissionReversalResult result = REVERSAL_CALCULATOR.calculate(
                buildRefundInput(input), buildItemStates(input), buildExistingRecords(records));
        Map<Long, CommissionRecordEntity> recordsById = new HashMap<>();
        for (CommissionRecordEntity record : records) {
            recordsById.put(record.getId(), record);
        }
        LocalDateTime reversedAt = input.refundedAt() == null ? LocalDateTime.now() : input.refundedAt();
        List<ReversalLedgerItem> ledgerItems = new ArrayList<>();
        for (ReversalLine line : result.reversals()) {
            long reversalCents = line.reversalAmount().cents();
            if (reversalCents <= 0) {
                continue;
            }
            CommissionRecordEntity record = recordsById.get(line.commissionRecordId());
            if (record == null) {
                throw new IllegalStateException(
                        "分润明细不存在，无法冲正: commissionRecordId=" + line.commissionRecordId());
            }
            ReversalSourceStatus sourceStatus = resolveSourceStatus(record.getStatus(), record.getId());
            CommissionReversalEntity reversal = insertReversal(tenantId, input, line, sourceStatus);
            if (reversal == null) {
                continue;
            }
            applyReversalToRecord(record, reversalCents, reversedAt);
            ledgerItems.add(new ReversalLedgerItem(reversal.getId(), line.commissionRecordId(),
                    line.beneficiaryDistributorId(), reversalCents, sourceStatus.name()));
        }
        if (!ledgerItems.isEmpty()) {
            commissionOutboxSupport.publishReversed(new CommissionReversedPayload(
                    tenantId, reverseOrderId, input.reverseNo(), orderId, ledgerItems, reversedAt));
        }
    }

    private void handleNoRecords(ReverseOrderRefundedEventInput input, long tenantId, long orderId, String reverseKey) {
        if (!eventConsumeIdempotencyPort.isConsumed(tenantId, CommissionEventConstants.GROUP_ORDER_CREATED,
                CommissionEventConstants.orderCreatedKey(orderId))) {
            throw new IllegalStateException("分润事件乱序：DistributionOrderCreated 尚未消费，orderId=" + orderId
                    + ", reverseOrderId=" + input.reverseOrderId());
        }
        log.info("COMMISSION_REVERSE_ZERO_COMMISSION_ORDER_SKIPPED tenantId={} orderId={} reverseOrderId={}",
                tenantId, orderId, input.reverseOrderId());
        eventConsumeIdempotencyPort.tryAcquire(tenantId, CommissionEventConstants.GROUP_REVERSE_REFUNDED, reverseKey);
    }

    private CommissionReversalEntity insertReversal(long tenantId,
                                                    ReverseOrderRefundedEventInput input,
                                                    ReversalLine line,
                                                    ReversalSourceStatus sourceStatus) {
        CommissionReversalEntity entity = new CommissionReversalEntity();
        entity.setTenantId(tenantId);
        entity.setReverseOrderId(input.reverseOrderId());
        entity.setOrderId(input.orderId());
        entity.setOrderItemId(line.orderItemId());
        entity.setCommissionRecordId(line.commissionRecordId());
        entity.setBeneficiaryDistributorId(line.beneficiaryDistributorId());
        entity.setReversalAmount(line.reversalAmount().cents());
        entity.setSourceStatus(sourceStatus);
        try {
            commissionReversalMapper.insert(entity);
            return entity;
        } catch (DuplicateKeyException e) {
            // 冲正流水已落库说明该明细已处理，整行跳过避免重复累加 reversed_amount
            log.info("COMMISSION_REVERSAL_DUPLICATE_SKIPPED tenantId={} reverseOrderId={} commissionRecordId={}",
                    tenantId, input.reverseOrderId(), line.commissionRecordId());
            return null;
        }
    }

    private void applyReversalToRecord(CommissionRecordEntity record, long reversalCents, LocalDateTime reversedAt) {
        long reversedBefore = record.getReversedAmount() == null ? 0L : record.getReversedAmount();
        long reversedAfter = Math.addExact(reversedBefore, reversalCents);
        record.setReversedAmount(reversedAfter);
        long commissionAmount = record.getCommissionAmount() == null ? 0L : record.getCommissionAmount();
        if (reversedAfter >= commissionAmount) {
            record.setStatus(CommissionStatus.FULLY_REVERSED);
            record.setReversedAt(reversedAt);
        }
        commissionRecordMapper.updateById(record);
    }

    private static OrderRefundInput buildRefundInput(ReverseOrderRefundedEventInput input) {
        if (!input.hasItemDetail()) {
            return OrderRefundInput.forOrderTotal(
                    input.reverseOrderId(), input.orderId(), Money.ofCents(input.refundAmount()));
        }
        Map<Long, Money> itemRefunds = new LinkedHashMap<>();
        for (ItemAllocationInput item : input.itemAllocations()) {
            itemRefunds.merge(item.orderItemId(), Money.ofCents(item.refundAmount()), Money::plus);
        }
        return OrderRefundInput.forItems(input.reverseOrderId(), input.orderId(), itemRefunds);
    }

    private static List<OrderItemRefundableState> buildItemStates(ReverseOrderRefundedEventInput input) {
        List<OrderItemRefundableState> states = new ArrayList<>(input.itemAllocations().size());
        for (ItemAllocationInput item : input.itemAllocations()) {
            long alreadyRefunded = Math.subtractExact(item.cumRefundedAmount(), item.refundAmount());
            states.add(new OrderItemRefundableState(item.orderItemId(),
                    Money.ofCents(item.itemCommissionableAmount()), Money.ofCents(alreadyRefunded)));
        }
        return states;
    }

    private static List<ExistingCommissionRecord> buildExistingRecords(List<CommissionRecordEntity> records) {
        List<ExistingCommissionRecord> existing = new ArrayList<>(records.size());
        for (CommissionRecordEntity record : records) {
            if (record.getStatus() == CommissionStatus.FULLY_REVERSED) {
                continue;
            }
            long reversed = record.getReversedAmount() == null ? 0L : record.getReversedAmount();
            existing.add(new ExistingCommissionRecord(record.getId(), record.getOrderId(), record.getOrderItemId(),
                    record.getBeneficiaryDistributorId(), record.getCommissionType(),
                    Money.ofCents(record.getCommissionAmount()), Money.ofCents(reversed), record.getStatus()));
        }
        return existing;
    }

    private static ReversalSourceStatus resolveSourceStatus(CommissionStatus status, long commissionRecordId) {
        if (status == CommissionStatus.PENDING) {
            return ReversalSourceStatus.FROZEN;
        }
        if (status == CommissionStatus.SETTLED) {
            return ReversalSourceStatus.SETTLED;
        }
        throw new IllegalStateException(
                "分润明细状态不可冲正: commissionRecordId=" + commissionRecordId + ", status=" + status);
    }
}
