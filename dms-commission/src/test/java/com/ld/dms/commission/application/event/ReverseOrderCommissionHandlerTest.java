package com.ld.dms.commission.application.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ld.dms.commission.api.CommissionOutboxEvents;
import com.ld.dms.commission.application.event.ReverseOrderRefundedEventInput.ItemAllocationInput;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionReversalEntity;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReverseOrderCommissionHandlerTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final long ORDER_ITEM_ID = 2001L;
    private static final long REVERSE_ORDER_ID = 9001L;
    private static final String REVERSE_NO = "REV-9001";
    private static final long BENEFICIARY_ID = 100L;
    private static final LocalDateTime REFUNDED_AT = LocalDateTime.of(2026, 12, 28, 10, 30, 0);

    private CommissionRecordMapper commissionRecordMapper;
    private CommissionReversalMapper commissionReversalMapper;
    private CommissionRuleMapper commissionRuleMapper;
    private EventConsumeIdempotencyPortStub idempotencyPort;
    private OutboxEventPublisher outboxEventPublisher;
    private RLock lock;
    private RedissonClient redissonClient;
    private ObjectMapper objectMapper;
    private ReverseOrderCommissionHandler handler;

    private final Map<Long, CommissionRecordEntity> recordsById = new LinkedHashMap<>();
    private final List<CommissionReversalEntity> insertedReversals = new ArrayList<>();
    private final AtomicLong reversalIdSequence = new AtomicLong(7000L);
    private final Set<Long> tenantIdsDuringAccess = new HashSet<>();
    private boolean duplicateKeyOnReversalInsert;
    private boolean duplicateKeyOnNextReversalInsert;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        recordsById.clear();
        insertedReversals.clear();
        reversalIdSequence.set(7000L);
        tenantIdsDuringAccess.clear();
        duplicateKeyOnReversalInsert = false;
        duplicateKeyOnNextReversalInsert = false;

        commissionRecordMapper = mock(CommissionRecordMapper.class);
        commissionReversalMapper = mock(CommissionReversalMapper.class);
        commissionRuleMapper = mock(CommissionRuleMapper.class);
        idempotencyPort = new EventConsumeIdempotencyPortStub();
        outboxEventPublisher = mock(OutboxEventPublisher.class);
        ObjectProvider<OutboxEventPublisher> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(outboxEventPublisher);
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        redissonClient = mock(RedissonClient.class);
        lock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), any())).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        when(commissionRecordMapper.selectList(any())).thenAnswer(invocation -> {
            tenantIdsDuringAccess.add(TenantContext.getTenantId());
            return new ArrayList<>(recordsById.values());
        });
        doAnswer(invocation -> {
            CommissionRecordEntity entity = invocation.getArgument(0);
            tenantIdsDuringAccess.add(TenantContext.getTenantId());
            recordsById.put(entity.getId(), entity);
            return 1;
        }).when(commissionRecordMapper).updateById(any(CommissionRecordEntity.class));
        doAnswer(invocation -> {
            CommissionReversalEntity entity = invocation.getArgument(0);
            tenantIdsDuringAccess.add(TenantContext.getTenantId());
            if (duplicateKeyOnReversalInsert || duplicateKeyOnNextReversalInsert) {
                duplicateKeyOnNextReversalInsert = false;
                throw new DuplicateKeyException("uk_idempotent_rev");
            }
            boolean exists = insertedReversals.stream().anyMatch(existing ->
                    existing.getTenantId().equals(entity.getTenantId())
                            && existing.getReverseOrderId().equals(entity.getReverseOrderId())
                            && existing.getCommissionRecordId().equals(entity.getCommissionRecordId()));
            if (exists) {
                throw new DuplicateKeyException("uk_idempotent_rev");
            }
            entity.setId(reversalIdSequence.getAndIncrement());
            insertedReversals.add(entity);
            return 1;
        }).when(commissionReversalMapper).insert(any(CommissionReversalEntity.class));

        CommissionOutboxSupport outboxSupport = new CommissionOutboxSupport(provider, objectMapper);
        CommissionOrderLockSupport lockSupport = new CommissionOrderLockSupport(redissonClient);
        handler = new ReverseOrderCommissionHandler(commissionRecordMapper, commissionReversalMapper,
                idempotencyPort, outboxSupport, lockSupport, new NoopTxManager());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static CommissionRecordEntity record(long id, long commissionAmount, long reversedAmount,
                                                CommissionStatus status) {
        CommissionRecordEntity entity = new CommissionRecordEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setOrderId(ORDER_ID);
        entity.setOrderItemId(ORDER_ITEM_ID);
        entity.setBeneficiaryDistributorId(BENEFICIARY_ID);
        entity.setCommissionType(CommissionType.DIRECT);
        entity.setDepthLevel(1);
        entity.setCommissionableAmount(10000L);
        entity.setRateBps(500);
        entity.setCommissionAmount(commissionAmount);
        entity.setReversedAmount(reversedAmount);
        entity.setStatus(status);
        return entity;
    }

    private static ReverseOrderRefundedEventInput refundInput(long reverseOrderId, long refundAmount,
                                                             long cumRefundedAmount, long itemBase) {
        return new ReverseOrderRefundedEventInput(TENANT_ID, reverseOrderId, "REV-" + reverseOrderId, ORDER_ID,
                refundAmount, true,
                List.of(new ItemAllocationInput(ORDER_ITEM_ID, refundAmount, cumRefundedAmount, itemBase)),
                REFUNDED_AT);
    }

    private void markOrderCreatedConsumed() {
        idempotencyPort.tryAcquire(TENANT_ID, CommissionEventConstants.GROUP_ORDER_CREATED,
                CommissionEventConstants.orderCreatedKey(ORDER_ID));
    }

    @Test
    void frozenStatePartialReversalMarksSourceStatusFrozenAndPublishesAggregatedEvent() throws Exception {
        CommissionRecordEntity frozen = record(501L, 500L, 0L, CommissionStatus.PENDING);
        recordsById.put(501L, frozen);

        handler.handle(refundInput(REVERSE_ORDER_ID, 1000L, 1000L, 10000L));

        verify(redissonClient).getLock("dms:commission:order-lock:7:1001");
        verify(lock).unlock();
        assertThat(tenantIdsDuringAccess).containsExactly(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isNull();

        // 500 * 1000 / 10000 = 50, partial -> keeps PENDING
        assertThat(frozen.getReversedAmount()).isEqualTo(50L);
        assertThat(frozen.getStatus()).isEqualTo(CommissionStatus.PENDING);
        assertThat(frozen.getReversedAt()).isNull();
        verify(commissionRecordMapper, times(1)).updateById(frozen);

        assertThat(insertedReversals).hasSize(1);
        CommissionReversalEntity reversal = insertedReversals.get(0);
        assertThat(reversal.getId()).isEqualTo(7000L);
        assertThat(reversal.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(reversal.getReverseOrderId()).isEqualTo(REVERSE_ORDER_ID);
        assertThat(reversal.getOrderId()).isEqualTo(ORDER_ID);
        assertThat(reversal.getOrderItemId()).isEqualTo(ORDER_ITEM_ID);
        assertThat(reversal.getCommissionRecordId()).isEqualTo(501L);
        assertThat(reversal.getBeneficiaryDistributorId()).isEqualTo(BENEFICIARY_ID);
        assertThat(reversal.getReversalAmount()).isEqualTo(50L);
        assertThat(reversal.getSourceStatus()).isEqualTo(ReversalSourceStatus.FROZEN);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getAggregateType()).isEqualTo(CommissionOutboxEvents.AGGREGATE_TYPE_COMMISSION);
        assertThat(event.getAggregateId()).isEqualTo(REVERSE_ORDER_ID);
        assertThat(event.getEventType()).isEqualTo(CommissionOutboxEvents.COMMISSION_REVERSED);
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.NEW);
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("tenantId").asLong()).isEqualTo(TENANT_ID);
        assertThat(payload.get("reverseOrderId").asLong()).isEqualTo(REVERSE_ORDER_ID);
        assertThat(payload.get("reverseNo").asText()).isEqualTo(REVERSE_NO);
        assertThat(payload.get("orderId").asLong()).isEqualTo(ORDER_ID);
        assertThat(payload.get("items")).hasSize(1);
        JsonNode item = payload.get("items").get(0);
        assertThat(item.get("reversalId").asLong()).isEqualTo(7000L);
        assertThat(item.get("commissionRecordId").asLong()).isEqualTo(501L);
        assertThat(item.get("beneficiaryDistributorId").asLong()).isEqualTo(BENEFICIARY_ID);
        assertThat(item.get("reversalAmount").asLong()).isEqualTo(50L);
        assertThat(item.get("sourceStatus").asText()).isEqualTo("FROZEN");
        assertThat(payload.get("reversedAt").isTextual()).isTrue();
        verifyNoInteractions(commissionRuleMapper);
    }

    @Test
    void settledStateFullReversalMarksSourceStatusSettledAndFullyReversed() throws Exception {
        CommissionRecordEntity settled = record(502L, 500L, 0L, CommissionStatus.SETTLED);
        recordsById.put(502L, settled);

        handler.handle(refundInput(REVERSE_ORDER_ID, 10000L, 10000L, 10000L));

        assertThat(settled.getReversedAmount()).isEqualTo(500L);
        assertThat(settled.getStatus()).isEqualTo(CommissionStatus.FULLY_REVERSED);
        assertThat(settled.getReversedAt()).isEqualTo(REFUNDED_AT);
        assertThat(insertedReversals).hasSize(1);
        assertThat(insertedReversals.get(0).getReversalAmount()).isEqualTo(500L);
        assertThat(insertedReversals.get(0).getSourceStatus()).isEqualTo(ReversalSourceStatus.SETTLED);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        JsonNode payload = objectMapper.readTree(eventCaptor.getValue().getPayloadJson());
        assertThat(payload.get("items").get(0).get("sourceStatus").asText()).isEqualTo("SETTLED");
        assertThat(payload.get("items").get(0).get("reversalAmount").asLong()).isEqualTo(500L);
        verifyNoInteractions(commissionRuleMapper);
    }

    @Test
    void multiplePartialRefundsFollowedByFullRefundZeroOutRemainingWithFallback() {
        CommissionRecordEntity entity = record(503L, 10L, 0L, CommissionStatus.SETTLED);
        entity.setCommissionableAmount(100L);
        recordsById.put(503L, entity);

        handler.handle(refundInput(9001L, 33L, 33L, 100L));
        assertThat(entity.getReversedAmount()).isEqualTo(3L);
        assertThat(entity.getStatus()).isEqualTo(CommissionStatus.SETTLED);

        handler.handle(refundInput(9002L, 33L, 66L, 100L));
        assertThat(entity.getReversedAmount()).isEqualTo(6L);
        assertThat(entity.getStatus()).isEqualTo(CommissionStatus.SETTLED);

        assertThat(entity.getReversedAt()).isNull();
        handler.handle(refundInput(9003L, 34L, 100L, 100L));
        assertThat(entity.getReversedAmount()).isEqualTo(10L);
        assertThat(entity.getStatus()).isEqualTo(CommissionStatus.FULLY_REVERSED);
        assertThat(entity.getReversedAt()).isEqualTo(REFUNDED_AT);

        assertThat(insertedReversals).extracting(CommissionReversalEntity::getReversalAmount)
                .containsExactly(3L, 3L, 4L);
        assertThat(insertedReversals).allSatisfy(reversal ->
                assertThat(reversal.getSourceStatus()).isEqualTo(ReversalSourceStatus.SETTLED));
        verify(outboxEventPublisher, times(3)).publish(any(OutboxEvent.class));
        verifyNoInteractions(commissionRuleMapper);
    }

    @Test
    void alreadyFullyReversedRecordIsSkipped() {
        CommissionRecordEntity fullyReversed = record(504L, 500L, 500L, CommissionStatus.FULLY_REVERSED);
        fullyReversed.setBeneficiaryDistributorId(101L);
        fullyReversed.setCommissionType(CommissionType.TIER_DIFF);
        CommissionRecordEntity active = record(505L, 500L, 0L, CommissionStatus.PENDING);
        recordsById.put(504L, fullyReversed);
        recordsById.put(505L, active);

        handler.handle(refundInput(REVERSE_ORDER_ID, 10000L, 10000L, 10000L));

        assertThat(fullyReversed.getReversedAmount()).isEqualTo(500L);
        assertThat(fullyReversed.getStatus()).isEqualTo(CommissionStatus.FULLY_REVERSED);
        assertThat(active.getReversedAmount()).isEqualTo(500L);
        assertThat(active.getStatus()).isEqualTo(CommissionStatus.FULLY_REVERSED);
        assertThat(insertedReversals).hasSize(1);
        assertThat(insertedReversals.get(0).getCommissionRecordId()).isEqualTo(505L);
        verify(commissionRecordMapper, times(1)).updateById(any(CommissionRecordEntity.class));
        assertThat(idempotencyPort.isConsumed(TENANT_ID, CommissionEventConstants.GROUP_REVERSE_REFUNDED,
                CommissionEventConstants.reverseRefundedKey(REVERSE_ORDER_ID))).isTrue();
        verifyNoInteractions(commissionRuleMapper);
    }

    @Test
    void duplicateConsumptionIsIdempotentAndDoesNotReprocess() {
        CommissionRecordEntity entity = record(506L, 500L, 0L, CommissionStatus.PENDING);
        recordsById.put(506L, entity);
        ReverseOrderRefundedEventInput input = refundInput(REVERSE_ORDER_ID, 1000L, 1000L, 10000L);

        handler.handle(input);
        handler.handle(input);

        assertThat(entity.getReversedAmount()).isEqualTo(50L);
        assertThat(insertedReversals).hasSize(1);
        verify(commissionRecordMapper, times(1)).updateById(any(CommissionRecordEntity.class));
        verify(commissionRecordMapper, times(1)).selectList(any());
        verify(outboxEventPublisher, times(1)).publish(any(OutboxEvent.class));
        verify(lock, times(2)).unlock();
    }

    @Test
    void outOfOrderRefundBeforeOrderCreatedThrowsRetryableAndWritesNoConsumeLog() {
        ReverseOrderRefundedEventInput input = refundInput(REVERSE_ORDER_ID, 1000L, 1000L, 10000L);

        assertThatThrownBy(() -> handler.handle(input))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("orderId=1001");

        assertThat(idempotencyPort.isConsumed(TENANT_ID, CommissionEventConstants.GROUP_REVERSE_REFUNDED,
                CommissionEventConstants.reverseRefundedKey(REVERSE_ORDER_ID))).isFalse();
        verify(commissionReversalMapper, never()).insert(any(CommissionReversalEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        verify(lock).unlock();
        assertThat(TenantContext.getTenantId()).isNull();
        verifyNoInteractions(commissionRuleMapper);
    }

    @Test
    void zeroCommissionOrderWithCreatedConsumedIsConsumedAndSkipped() {
        markOrderCreatedConsumed();

        handler.handle(refundInput(REVERSE_ORDER_ID, 1000L, 1000L, 10000L));

        assertThat(idempotencyPort.isConsumed(TENANT_ID, CommissionEventConstants.GROUP_REVERSE_REFUNDED,
                CommissionEventConstants.reverseRefundedKey(REVERSE_ORDER_ID))).isTrue();
        verify(commissionReversalMapper, never()).insert(any(CommissionReversalEntity.class));
        verify(commissionRecordMapper, never()).updateById(any(CommissionRecordEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        verify(lock).unlock();
        verifyNoInteractions(commissionRuleMapper);
    }

    @Test
    void duplicateKeyOnReversalInsertIsSkippedWithoutTouchingRecordOrOutbox() {
        CommissionRecordEntity entity = record(507L, 500L, 0L, CommissionStatus.PENDING);
        recordsById.put(507L, entity);
        duplicateKeyOnReversalInsert = true;

        handler.handle(refundInput(REVERSE_ORDER_ID, 1000L, 1000L, 10000L));

        assertThat(entity.getReversedAmount()).isZero();
        assertThat(entity.getStatus()).isEqualTo(CommissionStatus.PENDING);
        assertThat(insertedReversals).isEmpty();
        verify(commissionRecordMapper, never()).updateById(any(CommissionRecordEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        verifyNoInteractions(commissionRuleMapper);
    }

    private static final class EventConsumeIdempotencyPortStub implements EventConsumeIdempotencyPort {

        private final Set<String> keys = new HashSet<>();

        @Override
        public boolean tryAcquire(long tenantId, String consumerGroup, String eventKey) {
            return keys.add(tenantId + "|" + consumerGroup + "|" + eventKey);
        }

        @Override
        public boolean isConsumed(long tenantId, String consumerGroup, String eventKey) {
            return keys.contains(tenantId + "|" + consumerGroup + "|" + eventKey);
        }
    }

    private static final class NoopTxManager implements PlatformTransactionManager {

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
}
