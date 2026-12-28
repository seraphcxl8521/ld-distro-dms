package com.ld.dms.app.infrastructure.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.distributor.api.DistributorUpgradeFacade;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderSettledPayload;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 订单结算 Outbox 事件 → dms-distributor 自动晋升门面桥接：按净结算金额累加业绩（设计文档 010）。
 */
@Component
public class OrderSettledToDistributorUpgradeOutboxConsumer implements OutboxEventConsumer {

    private final ObjectMapper objectMapper;
    private final DistributorUpgradeFacade distributorUpgradeFacade;

    public OrderSettledToDistributorUpgradeOutboxConsumer(ObjectMapper objectMapper,
                                                          DistributorUpgradeFacade distributorUpgradeFacade) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.distributorUpgradeFacade = Objects.requireNonNull(distributorUpgradeFacade, "distributorUpgradeFacade");
    }

    @Override
    public boolean supports(String eventType) {
        return OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED.equals(eventType);
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public void consume(OutboxEventEntity event) {
        DistributionOrderSettledPayload payload = readPayload(event);
        distributorUpgradeFacade.onOrderSettled(
                payload.tenantId(),
                payload.orderId(),
                payload.directDistributorId(),
                payload.netSettledAmount());
    }

    private DistributionOrderSettledPayload readPayload(OutboxEventEntity event) {
        try {
            return objectMapper.readValue(event.getPayloadJson(), DistributionOrderSettledPayload.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Outbox 事件负载反序列化失败: eventId=" + event.getId()
                    + ", eventType=" + event.getEventType()
                    + ", payloadType=" + DistributionOrderSettledPayload.class.getSimpleName(), e);
        }
    }
}
