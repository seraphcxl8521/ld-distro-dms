package com.ld.dms.commission.application.event;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ld.dms.commission.api.CommissionOutboxEvents;
import com.ld.dms.commission.application.event.OrderCreatedEventInput.AttributionNodeInput;
import com.ld.dms.commission.application.event.OrderCreatedEventInput.OrderItemInput;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.domain.ItemOverrideSpec;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderCreatedCommissionHandlerTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final String ORDER_NO = "ORD-1001";
    private static final long RULE_ID = 11L;

    private CommissionRecordMapper commissionRecordMapper;
    private ActiveRuleProvider activeRuleProvider;
    private TenantQueryFacade tenantQueryFacade;
    private EventConsumeIdempotencyPortStub idempotencyPort;
    private OutboxEventPublisher outboxEventPublisher;
    private RLock lock;
    private RedissonClient redissonClient;
    private ObjectMapper objectMapper;
    private OrderCreatedCommissionHandler handler;
    private ListAppender<ILoggingEvent> logAppender;
    private final List<CommissionRecordEntity> inserted = new ArrayList<>();
    private final AtomicLong idSequence = new AtomicLong(5000L);
    private final Set<Long> tenantIdsDuringInsert = new HashSet<>();
    private boolean duplicateKeyOnSecondInsert;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        inserted.clear();
        idSequence.set(5000L);
        tenantIdsDuringInsert.clear();
        duplicateKeyOnSecondInsert = false;

        commissionRecordMapper = mock(CommissionRecordMapper.class);
        activeRuleProvider = mock(ActiveRuleProvider.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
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

        doAnswer(invocation -> {
            CommissionRecordEntity entity = invocation.getArgument(0);
            tenantIdsDuringInsert.add(TenantContext.getTenantId());
            if (duplicateKeyOnSecondInsert && inserted.size() == 1) {
                throw new DuplicateKeyException("uk_idempotent_item_ben");
            }
            entity.setId(idSequence.getAndIncrement());
            inserted.add(entity);
            return 1;
        }).when(commissionRecordMapper).insert(any(CommissionRecordEntity.class));

        CommissionProperties properties = new CommissionProperties();
        CommissionOutboxSupport outboxSupport = new CommissionOutboxSupport(provider, objectMapper);
        CommissionOrderLockSupport lockSupport = new CommissionOrderLockSupport(redissonClient);
        handler = new OrderCreatedCommissionHandler(commissionRecordMapper, activeRuleProvider, tenantQueryFacade,
                properties, idempotencyPort, outboxSupport, lockSupport, new NoopTxManager());

        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(OrderCreatedCommissionHandler.class)).addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(OrderCreatedCommissionHandler.class)).detachAppender(logAppender);
        TenantContext.clear();
    }

    private static TenantSettingSnapshot setting(int maxCommissionDepth, boolean selfPurchaseCommission) {
        return new TenantSettingSnapshot(TENANT_ID, true, selfPurchaseCommission, 7, maxCommissionDepth, 100L, 0, 0L);
    }

    private static ActiveRuleSnapshot hybridRule() {
        CommissionRuleSpec rule = new CommissionRuleSpec(RULE_ID, CommissionStrategyType.HYBRID,
                CalculationMode.RATE_BPS,
                Map.of(1, RateBps.of(500), 2, RateBps.of(200)),
                Map.of(1, RateBps.of(300), 3, RateBps.of(800), 4, RateBps.of(1000)),
                Map.of(), Map.of());
        return new ActiveRuleSnapshot(RULE_ID, rule, List.of());
    }

    private static OrderCreatedEventInput multiRowOrder(List<AttributionNodeInput> chain) {
        return new OrderCreatedEventInput(TENANT_ID, ORDER_ID, ORDER_NO, false, true,
                List.of(
                        new OrderItemInput(2001L, "SKU-1", "CAT-1", 1, 10000L),
                        new OrderItemInput(2002L, "SKU-2", "CAT-2", 2, 5000L)),
                chain);
    }

    private static List<AttributionNodeInput> fourNodeChain() {
        return List.of(
                new AttributionNodeInput(100L, 1),
                new AttributionNodeInput(200L, 1),
                new AttributionNodeInput(300L, 3),
                new AttributionNodeInput(400L, 4));
    }

    private void stubActiveRule() {
        when(activeRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.of(hybridRule()));
    }

    @Test
    void multiRowMultiLevelOrderPersistsRecordsAndPublishesSingleAggregatedEvent() throws Exception {
        stubActiveRule();
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(3, true));

        handler.handle(multiRowOrder(fourNodeChain()));

        verify(redissonClient).getLock("dms:commission:order-lock:7:1001");
        verify(lock).unlock();
        assertThat(tenantIdsDuringInsert).containsExactly(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isNull();

        // row 1: base 10000, chain truncated to depth 3
        // DIRECT D0=500, INDIRECT D1=200, TIER_DIFF D0=300, TIER_DIFF D2=500
        // row 2: base 5000 -> DIRECT D0=250, INDIRECT D1=100, TIER_DIFF D0=150, TIER_DIFF D2=250
        assertThat(inserted).hasSize(8);
        assertThat(inserted).allSatisfy(record -> {
            assertThat(record.getTenantId()).isEqualTo(TENANT_ID);
            assertThat(record.getOrderId()).isEqualTo(ORDER_ID);
            assertThat(record.getStatus()).isEqualTo(CommissionStatus.PENDING);
            assertThat(record.getReversedAmount()).isZero();
            assertThat(record.getId()).isNotNull();
        });
        assertRecord(inserted.get(0), 2001L, 100L, CommissionType.DIRECT, 1, 10000L, 500, 500L);
        assertRecord(inserted.get(1), 2001L, 200L, CommissionType.INDIRECT, 2, 10000L, 200, 200L);
        assertRecord(inserted.get(2), 2001L, 100L, CommissionType.TIER_DIFF, 1, 10000L, 300, 300L);
        assertRecord(inserted.get(3), 2001L, 300L, CommissionType.TIER_DIFF, 3, 10000L, 500, 500L);
        assertRecord(inserted.get(4), 2002L, 100L, CommissionType.DIRECT, 1, 5000L, 500, 250L);
        assertRecord(inserted.get(5), 2002L, 200L, CommissionType.INDIRECT, 2, 5000L, 200, 100L);
        assertRecord(inserted.get(6), 2002L, 100L, CommissionType.TIER_DIFF, 1, 5000L, 300, 150L);
        assertRecord(inserted.get(7), 2002L, 300L, CommissionType.TIER_DIFF, 3, 5000L, 500, 250L);
        assertThat(inserted).noneMatch(r -> r.getBeneficiaryDistributorId() == 400L);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher, times(1)).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getAggregateType()).isEqualTo(CommissionOutboxEvents.AGGREGATE_TYPE_COMMISSION);
        assertThat(event.getAggregateId()).isEqualTo(ORDER_ID);
        assertThat(event.getEventType()).isEqualTo(CommissionOutboxEvents.COMMISSION_CALCULATED);
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.NEW);
        assertThat(event.getRetryCount()).isZero();
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("tenantId").asLong()).isEqualTo(TENANT_ID);
        assertThat(payload.get("orderId").asLong()).isEqualTo(ORDER_ID);
        assertThat(payload.get("orderNo").asText()).isEqualTo(ORDER_NO);
        assertThat(payload.get("items")).hasSize(8);
        assertThat(payload.get("items").get(0).get("commissionRecordId").asLong()).isEqualTo(5000L);
        assertThat(payload.get("items").get(0).get("beneficiaryDistributorId").asLong()).isEqualTo(100L);
        assertThat(payload.get("items").get(0).get("amount").asLong()).isEqualTo(500L);
        assertThat(payload.get("items").get(3).get("amount").asLong()).isEqualTo(500L);
        assertThat(payload.get("items").get(7).get("amount").asLong()).isEqualTo(250L);
        assertThat(payload.get("calculatedAt").isTextual()).isTrue();
    }

    @Test
    void duplicateConsumptionIsSkippedIdempotently() {
        stubActiveRule();
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(3, true));
        OrderCreatedEventInput input = multiRowOrder(fourNodeChain());

        handler.handle(input);
        handler.handle(input);

        verify(commissionRecordMapper, times(8)).insert(any(CommissionRecordEntity.class));
        verify(outboxEventPublisher, times(1)).publish(any(OutboxEvent.class));
        assertThat(inserted).hasSize(8);
        verify(lock, times(2)).unlock();
    }

    @Test
    void missingActiveDefaultRuleConsumesAsZeroCommissionWithWarnLog() {
        when(activeRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.empty());

        handler.handle(multiRowOrder(fourNodeChain()));

        assertThat(idempotencyPort.tryAcquire(TENANT_ID, CommissionEventConstants.GROUP_ORDER_CREATED,
                CommissionEventConstants.orderCreatedKey(ORDER_ID))).isFalse();
        verify(commissionRecordMapper, never()).insert(any(CommissionRecordEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        verify(lock).unlock();
        assertThat(logAppender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("COMMISSION_ORDER_CREATED_NO_ACTIVE_RULE")
                    .contains("tenantId=7")
                    .contains("orderId=1001");
        });
    }

    @Test
    void allItemsExcludedByOverrideProducesNoRecordsAndNoOutboxEvent() {
        CommissionRuleSpec rule = new CommissionRuleSpec(RULE_ID, CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS, Map.of(1, RateBps.of(500)), Map.of(), Map.of(), Map.of());
        List<ItemOverrideSpec> overrides = List.of(
                new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", false, null),
                new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-2", false, null));
        when(activeRuleProvider.getActiveDefaultRule(TENANT_ID))
                .thenReturn(Optional.of(new ActiveRuleSnapshot(RULE_ID, rule, overrides)));
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(3, true));

        handler.handle(multiRowOrder(fourNodeChain()));

        assertThat(idempotencyPort.tryAcquire(TENANT_ID, CommissionEventConstants.GROUP_ORDER_CREATED,
                CommissionEventConstants.orderCreatedKey(ORDER_ID))).isFalse();
        verify(commissionRecordMapper, never()).insert(any(CommissionRecordEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
        verify(lock).unlock();
    }

    @Test
    void reducedTenantMaxCommissionDepthSafelyTruncatesBothMultiLevelAndTierDiff() {
        stubActiveRule();
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(1, true));

        handler.handle(multiRowOrder(fourNodeChain()));

        // depth=1 -> only D0 remains: DIRECT 500 + TIER_DIFF 300 on row 1, 250 + 150 on row 2
        assertThat(inserted).hasSize(4);
        assertThat(inserted).allMatch(r -> r.getBeneficiaryDistributorId() == 100L);
        assertRecord(inserted.get(0), 2001L, 100L, CommissionType.DIRECT, 1, 10000L, 500, 500L);
        assertRecord(inserted.get(1), 2001L, 100L, CommissionType.TIER_DIFF, 1, 10000L, 300, 300L);
        assertRecord(inserted.get(2), 2002L, 100L, CommissionType.DIRECT, 1, 5000L, 500, 250L);
        assertRecord(inserted.get(3), 2002L, 100L, CommissionType.TIER_DIFF, 1, 5000L, 300, 150L);
        verify(outboxEventPublisher, times(1)).publish(any(OutboxEvent.class));
    }

    @Test
    void duplicateKeyOnSingleRecordIsSwallowedAndSkippedFromOutbox() {
        CommissionRuleSpec rule = new CommissionRuleSpec(RULE_ID, CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS, Map.of(1, RateBps.of(500)), Map.of(), Map.of(), Map.of());
        when(activeRuleProvider.getActiveDefaultRule(TENANT_ID))
                .thenReturn(Optional.of(new ActiveRuleSnapshot(RULE_ID, rule, List.of())));
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(3, true));
        duplicateKeyOnSecondInsert = true;

        handler.handle(multiRowOrder(fourNodeChain()));

        // row 1 D0 inserts fine, row 2 D0 hits duplicate -> skipped; no exception escapes
        assertThat(inserted).hasSize(1);
        verify(outboxEventPublisher, times(1)).publish(any(OutboxEvent.class));
    }

    private static void assertRecord(CommissionRecordEntity record, long orderItemId, long beneficiaryId,
                                     CommissionType type, int depth, long commissionableAmount,
                                     int rateBps, long commissionAmount) {
        assertThat(record.getOrderItemId()).isEqualTo(orderItemId);
        assertThat(record.getBeneficiaryDistributorId()).isEqualTo(beneficiaryId);
        assertThat(record.getCommissionType()).isEqualTo(type);
        assertThat(record.getDepthLevel()).isEqualTo(depth);
        assertThat(record.getCommissionableAmount()).isEqualTo(commissionableAmount);
        assertThat(record.getRateBps()).isEqualTo(rateBps);
        assertThat(record.getCommissionAmount()).isEqualTo(commissionAmount);
    }

    private static final class EventConsumeIdempotencyPortStub
            implements com.ld.dms.common.outbox.EventConsumeIdempotencyPort {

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
