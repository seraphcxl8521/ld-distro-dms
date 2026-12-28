package com.ld.dms.commission.application.event;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ld.dms.commission.api.CommissionOutboxEvents;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.tenant.TenantContext;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
import static org.mockito.Mockito.when;

class OrderSettledCommissionHandlerTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final String ORDER_NO = "ORD-1001";
    private static final LocalDateTime SETTLED_AT = LocalDateTime.of(2026, 12, 28, 10, 30, 0);

    private CommissionRecordMapper commissionRecordMapper;
    private EventConsumeIdempotencyPortStub idempotencyPort;
    private OutboxEventPublisher outboxEventPublisher;
    private RLock lock;
    private RedissonClient redissonClient;
    private ObjectMapper objectMapper;
    private OrderSettledCommissionHandler handler;
    private final List<CommissionRecordEntity> updated = new ArrayList<>();
    private final Set<Long> tenantIdsDuringQuery = new HashSet<>();
    private List<CommissionRecordEntity> storedRecords = new ArrayList<>();

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, CommissionRecordEntity.class);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        updated.clear();
        tenantIdsDuringQuery.clear();
        storedRecords = new ArrayList<>();

        commissionRecordMapper = mock(CommissionRecordMapper.class);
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

        when(commissionRecordMapper.selectList(any(LambdaQueryWrapper.class))).thenAnswer(invocation -> {
            tenantIdsDuringQuery.add(TenantContext.getTenantId());
            return storedRecords;
        });
        doAnswer(invocation -> {
            tenantIdsDuringQuery.add(TenantContext.getTenantId());
            updated.add(invocation.getArgument(0));
            return 1;
        }).when(commissionRecordMapper).updateById(any(CommissionRecordEntity.class));

        CommissionOutboxSupport outboxSupport = new CommissionOutboxSupport(provider, objectMapper);
        CommissionOrderLockSupport lockSupport = new CommissionOrderLockSupport(redissonClient);
        handler = new OrderSettledCommissionHandler(commissionRecordMapper, idempotencyPort, outboxSupport,
                lockSupport, new NoopTxManager());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static CommissionRecordEntity record(long id, long beneficiaryId, long commissionAmount,
                                                 long reversedAmount, CommissionStatus status) {
        CommissionRecordEntity entity = new CommissionRecordEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setOrderId(ORDER_ID);
        entity.setOrderItemId(2001L);
        entity.setBeneficiaryDistributorId(beneficiaryId);
        entity.setCommissionType(CommissionType.DIRECT);
        entity.setDepthLevel(1);
        entity.setCommissionableAmount(10000L);
        entity.setRateBps(500);
        entity.setCommissionAmount(commissionAmount);
        entity.setReversedAmount(reversedAmount);
        entity.setStatus(status);
        return entity;
    }

    private static OrderSettledEventInput input() {
        return new OrderSettledEventInput(TENANT_ID, ORDER_ID, ORDER_NO, SETTLED_AT);
    }

    private void markCreatedConsumed() {
        idempotencyPort.tryAcquire(TENANT_ID, CommissionEventConstants.GROUP_ORDER_CREATED,
                CommissionEventConstants.orderCreatedKey(ORDER_ID));
    }

    @Test
    void fullSettlementMarksRecordsSettledAndPublishesSingleAggregatedEvent() throws Exception {
        storedRecords = new ArrayList<>(List.of(
                record(5001L, 100L, 500L, 0L, CommissionStatus.PENDING),
                record(5002L, 200L, 200L, 0L, CommissionStatus.PENDING)));

        handler.handle(input());

        verify(redissonClient).getLock("dms:commission:order-lock:7:1001");
        verify(lock).unlock();
        assertThat(tenantIdsDuringQuery).containsExactly(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isNull();

        assertThat(updated).hasSize(2);
        assertThat(updated).allSatisfy(record -> {
            assertThat(record.getStatus()).isEqualTo(CommissionStatus.SETTLED);
            assertThat(record.getSettledAt()).isEqualTo(SETTLED_AT);
        });
        assertThat(idempotencyPort.isConsumed(TENANT_ID, CommissionEventConstants.GROUP_ORDER_SETTLED,
                CommissionEventConstants.orderSettledKey(ORDER_ID))).isTrue();

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getAggregateType()).isEqualTo(CommissionOutboxEvents.AGGREGATE_TYPE_COMMISSION);
        assertThat(event.getAggregateId()).isEqualTo(ORDER_ID);
        assertThat(event.getEventType()).isEqualTo(CommissionOutboxEvents.COMMISSION_SETTLED);
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.NEW);
        assertThat(event.getRetryCount()).isZero();
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("tenantId").asLong()).isEqualTo(TENANT_ID);
        assertThat(payload.get("orderId").asLong()).isEqualTo(ORDER_ID);
        assertThat(payload.get("orderNo").asText()).isEqualTo(ORDER_NO);
        assertThat(payload.get("items")).hasSize(2);
        assertThat(payload.get("items").get(0).get("commissionRecordId").asLong()).isEqualTo(5001L);
        assertThat(payload.get("items").get(0).get("beneficiaryDistributorId").asLong()).isEqualTo(100L);
        assertThat(payload.get("items").get(0).get("amount").asLong()).isEqualTo(500L);
        assertThat(payload.get("items").get(1).get("commissionRecordId").asLong()).isEqualTo(5002L);
        assertThat(payload.get("items").get(1).get("amount").asLong()).isEqualTo(200L);
        assertThat(payload.get("settledAt").isTextual()).isTrue();
    }

    @Test
    void partialReversalSettlesAtNetAmount() throws Exception {
        storedRecords = new ArrayList<>(List.of(
                record(5001L, 100L, 500L, 200L, CommissionStatus.PENDING),
                record(5002L, 200L, 300L, 0L, CommissionStatus.PENDING)));

        handler.handle(input());

        assertThat(updated).hasSize(2);
        assertThat(updated).allSatisfy(record -> {
            assertThat(record.getStatus()).isEqualTo(CommissionStatus.SETTLED);
            assertThat(record.getSettledAt()).isEqualTo(SETTLED_AT);
        });
        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        JsonNode payload = objectMapper.readTree(eventCaptor.getValue().getPayloadJson());
        assertThat(payload.get("items")).hasSize(2);
        assertThat(payload.get("items").get(0).get("commissionRecordId").asLong()).isEqualTo(5001L);
        assertThat(payload.get("items").get(0).get("amount").asLong()).isEqualTo(300L);
        assertThat(payload.get("items").get(1).get("amount").asLong()).isEqualTo(300L);
    }

    @Test
    void fullyReversedRecordsAreNotSettledAndPublishNoOutbox() {
        storedRecords = new ArrayList<>(List.of(
                record(5001L, 100L, 500L, 500L, CommissionStatus.FULLY_REVERSED),
                record(5002L, 200L, 200L, 200L, CommissionStatus.FULLY_REVERSED)));

        handler.handle(input());

        assertThat(updated).isEmpty();
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        assertThat(idempotencyPort.isConsumed(TENANT_ID, CommissionEventConstants.GROUP_ORDER_SETTLED,
                CommissionEventConstants.orderSettledKey(ORDER_ID))).isTrue();
        verify(lock).unlock();
    }

    @Test
    void pendingRecordWithZeroNetAmountIsSettledButExcludedFromOutbox() {
        storedRecords = new ArrayList<>(List.of(
                record(5001L, 100L, 500L, 500L, CommissionStatus.PENDING)));

        handler.handle(input());

        assertThat(updated).hasSize(1);
        assertThat(updated.get(0).getStatus()).isEqualTo(CommissionStatus.SETTLED);
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void duplicateConsumptionIsSkippedIdempotently() {
        idempotencyPort.tryAcquire(TENANT_ID, CommissionEventConstants.GROUP_ORDER_SETTLED,
                CommissionEventConstants.orderSettledKey(ORDER_ID));
        storedRecords = new ArrayList<>(List.of(
                record(5001L, 100L, 500L, 0L, CommissionStatus.PENDING)));

        handler.handle(input());

        verify(commissionRecordMapper, never()).selectList(any(LambdaQueryWrapper.class));
        assertThat(updated).isEmpty();
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        verify(lock).unlock();
    }

    @Test
    void outOfOrderSettledBeforeCreatedThrowsRetryableWithoutConsumeLog() {
        // no records and Created not yet consumed
        assertThatThrownBy(() -> handler.handle(input()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("OrderCreated not yet consumed for orderId=" + ORDER_ID);

        assertThat(idempotencyPort.isConsumed(TENANT_ID, CommissionEventConstants.GROUP_ORDER_SETTLED,
                CommissionEventConstants.orderSettledKey(ORDER_ID))).isFalse();
        assertThat(updated).isEmpty();
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        verify(lock).unlock();
    }

    @Test
    void zeroCommissionOrderWithCreatedConsumedIsSkippedNormally() {
        markCreatedConsumed();

        handler.handle(input());

        verify(commissionRecordMapper, never()).updateById(any(CommissionRecordEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        assertThat(idempotencyPort.isConsumed(TENANT_ID, CommissionEventConstants.GROUP_ORDER_SETTLED,
                CommissionEventConstants.orderSettledKey(ORDER_ID))).isTrue();
        verify(lock).unlock();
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
