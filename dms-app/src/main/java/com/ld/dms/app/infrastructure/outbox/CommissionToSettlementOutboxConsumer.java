package com.ld.dms.app.infrastructure.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.commission.api.CommissionOutboxEvents;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionCalculatedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionLedgerItem;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionReversedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionSettledPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.ReversalLedgerItem;
import com.ld.dms.settlement.application.ledger.SettlementLedgerService;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 分润域 Outbox 事件 → dms-settlement 账本桥接：遍历明细按 bizKey 明细级幂等逐条入账/冲正（设计文档 012）。
 */
@Component
public class CommissionToSettlementOutboxConsumer implements OutboxEventConsumer {

    private final ObjectMapper objectMapper;
    private final SettlementLedgerService settlementLedgerService;

    public CommissionToSettlementOutboxConsumer(ObjectMapper objectMapper,
                                                SettlementLedgerService settlementLedgerService) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.settlementLedgerService = Objects.requireNonNull(settlementLedgerService, "settlementLedgerService");
    }

    @Override
    public boolean supports(String eventType) {
        return CommissionOutboxEvents.COMMISSION_CALCULATED.equals(eventType)
                || CommissionOutboxEvents.COMMISSION_SETTLED.equals(eventType)
                || CommissionOutboxEvents.COMMISSION_REVERSED.equals(eventType);
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public void consume(OutboxEventEntity event) {
        String eventType = event.getEventType();
        if (CommissionOutboxEvents.COMMISSION_CALCULATED.equals(eventType)) {
            handleCalculated(readPayload(event, CommissionCalculatedPayload.class));
        } else if (CommissionOutboxEvents.COMMISSION_SETTLED.equals(eventType)) {
            handleSettled(readPayload(event, CommissionSettledPayload.class));
        } else if (CommissionOutboxEvents.COMMISSION_REVERSED.equals(eventType)) {
            handleReversed(readPayload(event, CommissionReversedPayload.class));
        } else {
            throw new IllegalArgumentException("Unsupported commission eventType: " + eventType);
        }
    }

    private void handleCalculated(CommissionCalculatedPayload payload) {
        for (CommissionLedgerItem item : payload.items()) {
            settlementLedgerService.freezeCommission(
                    payload.tenantId(),
                    item.beneficiaryDistributorId(),
                    "COMM_CALC:" + item.commissionRecordId(),
                    payload.orderNo(),
                    item.amount());
        }
    }

    private void handleSettled(CommissionSettledPayload payload) {
        for (CommissionLedgerItem item : payload.items()) {
            settlementLedgerService.settleCommission(
                    payload.tenantId(),
                    item.beneficiaryDistributorId(),
                    "COMM_SETTLE:" + item.commissionRecordId(),
                    payload.orderNo(),
                    item.amount());
        }
    }

    private void handleReversed(CommissionReversedPayload payload) {
        for (ReversalLedgerItem item : payload.items()) {
            String bizKey = "COMM_REV:" + item.reversalId();
            if ("FROZEN".equals(item.sourceStatus())) {
                settlementLedgerService.reverseFrozenCommission(
                        payload.tenantId(),
                        item.beneficiaryDistributorId(),
                        bizKey,
                        payload.reverseNo(),
                        item.reversalAmount());
            } else if ("SETTLED".equals(item.sourceStatus())) {
                settlementLedgerService.reverseSettledCommission(
                        payload.tenantId(),
                        item.beneficiaryDistributorId(),
                        bizKey,
                        payload.reverseNo(),
                        item.reversalAmount());
            } else {
                throw new IllegalArgumentException("Unknown commission reversal sourceStatus: "
                        + item.sourceStatus() + ", reversalId=" + item.reversalId());
            }
        }
    }

    private <T> T readPayload(OutboxEventEntity event, Class<T> payloadType) {
        try {
            return objectMapper.readValue(event.getPayloadJson(), payloadType);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Outbox 事件负载反序列化失败: eventId=" + event.getId()
                    + ", eventType=" + event.getEventType()
                    + ", payloadType=" + payloadType.getSimpleName(), e);
        }
    }
}
