package com.ld.dms.commission.application.event;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionLedgerItem;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionSettledPayload;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 消费 DistributionOrderSettled：订单锁 + 乱序/0 分润区分 + 幂等抢占 + PENDING 记录转 SETTLED + 聚合 CommissionSettled 事件。
 */
@Service
public class OrderSettledCommissionHandler {

    private final CommissionRecordMapper commissionRecordMapper;
    private final EventConsumeIdempotencyPort eventConsumeIdempotencyPort;
    private final CommissionOutboxSupport commissionOutboxSupport;
    private final CommissionOrderLockSupport commissionOrderLockSupport;
    private final TransactionTemplate transactionTemplate;

    public OrderSettledCommissionHandler(CommissionRecordMapper commissionRecordMapper,
                                         EventConsumeIdempotencyPort eventConsumeIdempotencyPort,
                                         CommissionOutboxSupport commissionOutboxSupport,
                                         CommissionOrderLockSupport commissionOrderLockSupport,
                                         PlatformTransactionManager transactionManager) {
        this.commissionRecordMapper = Objects.requireNonNull(commissionRecordMapper, "commissionRecordMapper");
        this.eventConsumeIdempotencyPort = Objects.requireNonNull(eventConsumeIdempotencyPort, "eventConsumeIdempotencyPort");
        this.commissionOutboxSupport = Objects.requireNonNull(commissionOutboxSupport, "commissionOutboxSupport");
        this.commissionOrderLockSupport = Objects.requireNonNull(commissionOrderLockSupport, "commissionOrderLockSupport");
        this.transactionTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
    }

    public void handle(OrderSettledEventInput input) {
        Objects.requireNonNull(input, "input");
        TenantContext.runInTenant(input.tenantId(), () -> commissionOrderLockSupport.runWithOrderLock(
                input.tenantId(), input.orderId(), () -> transactionTemplate.executeWithoutResult(status -> doHandle(input))));
    }

    private void doHandle(OrderSettledEventInput input) {
        long tenantId = input.tenantId();
        long orderId = input.orderId();
        String settledKey = CommissionEventConstants.orderSettledKey(orderId);
        if (eventConsumeIdempotencyPort.isConsumed(tenantId, CommissionEventConstants.GROUP_ORDER_SETTLED, settledKey)) {
            return;
        }
        List<CommissionRecordEntity> records = commissionRecordMapper.selectList(
                new LambdaQueryWrapper<CommissionRecordEntity>()
                        .eq(CommissionRecordEntity::getTenantId, tenantId)
                        .eq(CommissionRecordEntity::getOrderId, orderId));
        if (records.isEmpty()) {
            if (!eventConsumeIdempotencyPort.isConsumed(tenantId, CommissionEventConstants.GROUP_ORDER_CREATED,
                    CommissionEventConstants.orderCreatedKey(orderId))) {
                throw new IllegalStateException("OrderCreated not yet consumed for orderId=" + orderId);
            }
            eventConsumeIdempotencyPort.tryAcquire(tenantId, CommissionEventConstants.GROUP_ORDER_SETTLED, settledKey);
            return;
        }
        if (!eventConsumeIdempotencyPort.tryAcquire(tenantId, CommissionEventConstants.GROUP_ORDER_SETTLED, settledKey)) {
            return;
        }
        LocalDateTime settledAt = input.settledAt() == null ? LocalDateTime.now() : input.settledAt();
        List<CommissionLedgerItem> ledgerItems = new ArrayList<>();
        for (CommissionRecordEntity record : records) {
            if (record.getStatus() != CommissionStatus.PENDING) {
                continue;
            }
            long netAmount = record.getCommissionAmount() - record.getReversedAmount();
            record.setStatus(CommissionStatus.SETTLED);
            record.setSettledAt(settledAt);
            commissionRecordMapper.updateById(record);
            if (netAmount > 0) {
                ledgerItems.add(new CommissionLedgerItem(
                        record.getId(),
                        record.getBeneficiaryDistributorId(),
                        netAmount));
            }
        }
        if (!ledgerItems.isEmpty()) {
            commissionOutboxSupport.publishSettled(new CommissionSettledPayload(
                    tenantId, orderId, input.orderNo(), ledgerItems, settledAt));
        }
    }
}
