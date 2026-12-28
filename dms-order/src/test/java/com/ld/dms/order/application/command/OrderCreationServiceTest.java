package com.ld.dms.order.application.command;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.AttributionSnapshotFacade;
import com.ld.dms.distributor.api.AttributionSnapshotFacade.AttributionNode;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.domain.AttributionSnapshotEntity;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.infrastructure.mapper.AttributionSnapshotMapper;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderCreationServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long ORDER_ID = 1001L;
    private static final long DISTRIBUTOR_ID = 55L;
    private static final String CHANNEL = "MALL";
    private static final String EXT_ORDER_NO = "EXT-1001";

    private DistributionOrderMapper distributionOrderMapper;
    private OrderItemMapper orderItemMapper;
    private AttributionSnapshotMapper attributionSnapshotMapper;
    private TenantQueryFacade tenantQueryFacade;
    private AttributionSnapshotFacade attributionSnapshotFacade;
    private OutboxEventPublisher outboxEventPublisher;
    private ObjectMapper objectMapper;
    private OrderOutboxSupport orderOutboxSupport;
    private OrderCreationService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        distributionOrderMapper = mock(DistributionOrderMapper.class);
        orderItemMapper = mock(OrderItemMapper.class);
        attributionSnapshotMapper = mock(AttributionSnapshotMapper.class);
        tenantQueryFacade = mock(TenantQueryFacade.class);
        attributionSnapshotFacade = mock(AttributionSnapshotFacade.class);
        outboxEventPublisher = mock(OutboxEventPublisher.class);
        ObjectProvider<OutboxEventPublisher> provider = providerOf(outboxEventPublisher);
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        orderOutboxSupport = new OrderOutboxSupport(provider, objectMapper);
        service = new OrderCreationService(distributionOrderMapper, orderItemMapper,
                attributionSnapshotMapper, tenantQueryFacade, attributionSnapshotFacade,
                orderOutboxSupport, objectMapper);
        TenantContext.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void stubInsertAssignsId() {
        doAnswer(invocation -> {
            DistributionOrderEntity entity = invocation.getArgument(0);
            entity.setId(ORDER_ID);
            return 1;
        }).when(distributionOrderMapper).insert(any(DistributionOrderEntity.class));
        doAnswer(invocation -> {
            OrderItemEntity entity = invocation.getArgument(0);
            entity.setId(2000L + entity.getExternalItemId().hashCode());
            return 1;
        }).when(orderItemMapper).insert(any(OrderItemEntity.class));
    }

    private void stubSetting(boolean selfPurchaseCommission) {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(new TenantSettingSnapshot(
                TENANT_ID, true, selfPurchaseCommission, 7, 3, 100L, 0, 0L));
    }

    private void stubChain() {
        when(attributionSnapshotFacade.snapshotChain(TENANT_ID, DISTRIBUTOR_ID)).thenReturn(List.of(
                new AttributionNode(DISTRIBUTOR_ID, 0, 1L, 2, DistributorStatus.ACTIVE),
                new AttributionNode(50L, 1, 2L, 3, DistributorStatus.FROZEN)));
    }

    private CreatePaidOrderCommand normalCommand() {
        return new CreatePaidOrderCommand(
                CHANNEL,
                EXT_ORDER_NO,
                DISTRIBUTOR_ID,
                "BUYER-1",
                true,
                10000L,
                500L,
                List.of(
                        new ItemInput("ITEM-1", "SKU-1", "CAT-1", "商品一", 2, 6000L, 5000L),
                        new ItemInput("ITEM-2", "SKU-2", null, "商品二", 1, 3500L, null)));
    }

    @Test
    void createPaidOrderPersistsOrderItemsSnapshotAndOutbox() throws Exception {
        stubInsertAssignsId();
        stubSetting(true);
        stubChain();

        OrderCommandResult result = service.createPaidOrder(normalCommand());

        assertThat(result.orderId()).isEqualTo(ORDER_ID);
        assertThat(result.orderNo()).startsWith("ORD");
        assertThat(result.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(result.idempotentReplay()).isFalse();

        ArgumentCaptor<DistributionOrderEntity> orderCaptor = ArgumentCaptor.forClass(DistributionOrderEntity.class);
        verify(distributionOrderMapper).insert(orderCaptor.capture());
        DistributionOrderEntity order = orderCaptor.getValue();
        assertThat(order.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(order.getExternalOrderNo()).isEqualTo(EXT_ORDER_NO);
        assertThat(order.getChannelCode()).isEqualTo(CHANNEL);
        assertThat(order.getDistributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(order.getBuyerExternalId()).isEqualTo("BUYER-1");
        assertThat(order.getIsSelfPurchase()).isTrue();
        assertThat(order.getTotalPaidAmount()).isEqualTo(10000L);
        assertThat(order.getFreightAmount()).isEqualTo(500L);
        // 5000 + 3500（ITEM-2 默认取 paidAmount）
        assertThat(order.getCommissionableAmount()).isEqualTo(8500L);
        assertThat(order.getRefundedAmount()).isEqualTo(0L);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getSettlementHold()).isFalse();
        assertThat(order.getPaidAt()).isNotNull();
        assertThat(order.getShippedAt()).isNull();
        assertThat(order.getClosedAt()).isNull();

        ArgumentCaptor<OrderItemEntity> itemCaptor = ArgumentCaptor.forClass(OrderItemEntity.class);
        verify(orderItemMapper, org.mockito.Mockito.times(2)).insert(itemCaptor.capture());
        List<OrderItemEntity> items = itemCaptor.getAllValues();
        assertThat(items).extracting(OrderItemEntity::getExternalItemId).containsExactly("ITEM-1", "ITEM-2");
        assertThat(items).allSatisfy(item -> {
            assertThat(item.getTenantId()).isEqualTo(TENANT_ID);
            assertThat(item.getOrderId()).isEqualTo(ORDER_ID);
            assertThat(item.getRefundedQuantity()).isZero();
            assertThat(item.getRefundedAmount()).isEqualTo(0L);
        });
        assertThat(items.get(0).getCommissionableAmount()).isEqualTo(5000L);
        assertThat(items.get(1).getCommissionableAmount()).isEqualTo(3500L);

        ArgumentCaptor<AttributionSnapshotEntity> snapshotCaptor =
                ArgumentCaptor.forClass(AttributionSnapshotEntity.class);
        verify(attributionSnapshotMapper).insert(snapshotCaptor.capture());
        AttributionSnapshotEntity snapshot = snapshotCaptor.getValue();
        assertThat(snapshot.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(snapshot.getOrderId()).isEqualTo(ORDER_ID);
        assertThat(snapshot.getDirectDistributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(snapshot.getSelfPurchaseEnabled()).isTrue();
        assertThat(snapshot.getRuleVersion()).isNull();
        JsonNode chain = objectMapper.readTree(snapshot.getChainJson());
        assertThat(chain).hasSize(2);
        assertThat(chain.get(0).get("distributorId").asLong()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(chain.get(0).get("level").asInt()).isZero();
        assertThat(chain.get(0).get("tierId").asLong()).isEqualTo(1L);
        assertThat(chain.get(0).get("tierLevel").asInt()).isEqualTo(2);
        assertThat(chain.get(0).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(chain.get(1).get("distributorId").asLong()).isEqualTo(50L);
        assertThat(chain.get(1).get("level").asInt()).isEqualTo(1);
        assertThat(chain.get(1).get("status").asText()).isEqualTo("FROZEN");

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getAggregateType()).isEqualTo(OrderOutboxEvents.AGGREGATE_TYPE_ORDER);
        assertThat(event.getAggregateId()).isEqualTo(ORDER_ID);
        assertThat(event.getEventType()).isEqualTo(OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED);
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.NEW);
        assertThat(event.getRetryCount()).isZero();
        JsonNode payload = objectMapper.readTree(event.getPayloadJson());
        assertThat(payload.get("tenantId").asLong()).isEqualTo(TENANT_ID);
        assertThat(payload.get("orderId").asLong()).isEqualTo(ORDER_ID);
        assertThat(payload.get("orderNo").asText()).isEqualTo(order.getOrderNo());
        assertThat(payload.get("externalOrderNo").asText()).isEqualTo(EXT_ORDER_NO);
        assertThat(payload.get("channelCode").asText()).isEqualTo(CHANNEL);
        assertThat(payload.get("directDistributorId").asLong()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(payload.get("isSelfPurchase").asBoolean()).isTrue();
        assertThat(payload.get("selfPurchaseEnabled").asBoolean()).isTrue();
        assertThat(payload.get("totalPaidAmount").asLong()).isEqualTo(10000L);
        assertThat(payload.get("freightAmount").asLong()).isEqualTo(500L);
        assertThat(payload.get("commissionableAmount").asLong()).isEqualTo(8500L);
        assertThat(payload.get("items")).hasSize(2);
        assertThat(payload.get("items").get(0).get("externalItemId").asText()).isEqualTo("ITEM-1");
        assertThat(payload.get("items").get(0).get("commissionableAmount").asLong()).isEqualTo(5000L);
        assertThat(payload.get("items").get(1).get("commissionableAmount").asLong()).isEqualTo(3500L);
        assertThat(payload.get("attributionChain")).hasSize(2);
        assertThat(payload.get("attributionChain").get(1).get("status").asText()).isEqualTo("FROZEN");
        assertThat(payload.get("createdAt").isTextual()).isTrue();
    }

    @Test
    void createPaidOrderPersistsProvidedPaidAtAndFallsBackToNowWhenAbsent() {
        stubInsertAssignsId();
        stubSetting(false);
        stubChain();
        LocalDateTime customPaidAt = LocalDateTime.of(2026, 12, 1, 8, 30, 15);
        CreatePaidOrderCommand command = new CreatePaidOrderCommand(
                CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 1000L, 0L,
                List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品一", 1, 1000L, null)),
                customPaidAt);

        service.createPaidOrder(command);

        ArgumentCaptor<DistributionOrderEntity> orderCaptor = ArgumentCaptor.forClass(DistributionOrderEntity.class);
        verify(distributionOrderMapper).insert(orderCaptor.capture());
        assertThat(orderCaptor.getValue().getPaidAt()).isEqualTo(customPaidAt);

        LocalDateTime beforeFallback = LocalDateTime.now();
        service.createPaidOrder(normalCommand());
        LocalDateTime afterFallback = LocalDateTime.now();
        ArgumentCaptor<DistributionOrderEntity> fallbackCaptor = ArgumentCaptor.forClass(DistributionOrderEntity.class);
        verify(distributionOrderMapper, org.mockito.Mockito.times(2)).insert(fallbackCaptor.capture());
        LocalDateTime fallbackPaidAt = fallbackCaptor.getAllValues().get(1).getPaidAt();
        assertThat(fallbackPaidAt).isBetween(beforeFallback, afterFallback);
    }

    @Test
    void createPaidOrderDefaultsSelfPurchaseToFalseAndUsesTenantSetting() throws Exception {
        stubInsertAssignsId();
        stubSetting(false);
        stubChain();
        CreatePaidOrderCommand command = new CreatePaidOrderCommand(
                CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, null, 1000L, 0L,
                List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品一", 1, 1000L, null)));

        OrderCommandResult result = service.createPaidOrder(command);

        assertThat(result.orderStatus()).isEqualTo(OrderStatus.PAID);
        ArgumentCaptor<AttributionSnapshotEntity> snapshotCaptor =
                ArgumentCaptor.forClass(AttributionSnapshotEntity.class);
        verify(attributionSnapshotMapper).insert(snapshotCaptor.capture());
        assertThat(snapshotCaptor.getValue().getSelfPurchaseEnabled()).isFalse();
        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher).publish(eventCaptor.capture());
        JsonNode payload = objectMapper.readTree(eventCaptor.getValue().getPayloadJson());
        assertThat(payload.get("isSelfPurchase").asBoolean()).isFalse();
        assertThat(payload.get("selfPurchaseEnabled").asBoolean()).isFalse();
    }

    @Test
    void rejectsWhenItemsPlusFreightDoesNotEqualTotalPaid() {
        CreatePaidOrderCommand command = new CreatePaidOrderCommand(
                CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 10000L, 500L,
                List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品一", 1, 9000L, null)));

        assertBusinessError(() -> service.createPaidOrder(command), ErrorCode.ORDER_AMOUNT_INVALID);
        verify(distributionOrderMapper, never()).insert(any(DistributionOrderEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void rejectsZeroCommissionableOrder() {
        CreatePaidOrderCommand command = new CreatePaidOrderCommand(
                CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 10000L, 500L,
                List.of(
                        new ItemInput("ITEM-1", "SKU-1", null, "赠品", 1, 9500L, 0L),
                        new ItemInput("ITEM-2", "SKU-2", null, "运费商品", 1, 0L, 0L)));

        assertBusinessError(() -> service.createPaidOrder(command), ErrorCode.ORDER_AMOUNT_INVALID);
        verify(distributionOrderMapper, never()).insert(any(DistributionOrderEntity.class));
    }

    @Test
    void rejectsInvalidItemAndAmountInputs() {
        List<CreatePaidOrderCommand> invalidCommands = List.of(
                new CreatePaidOrderCommand(CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 0L, 0L,
                        List.of()),
                new CreatePaidOrderCommand(CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 2000L, 0L,
                        List.of(
                                new ItemInput("ITEM-1", "SKU-1", null, "商品", 1, 1000L, null),
                                new ItemInput("ITEM-1", "SKU-2", null, "商品", 1, 1000L, null))),
                new CreatePaidOrderCommand(CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 1000L, 0L,
                        List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品", 0, 1000L, null))),
                new CreatePaidOrderCommand(CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 1000L, -1L,
                        List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品", 1, 1001L, null))),
                new CreatePaidOrderCommand(CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 1000L, 0L,
                        List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品", 1, 1000L, 1001L))),
                new CreatePaidOrderCommand(CHANNEL, EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 1000L, 0L,
                        List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品", 1, 1000L, -1L))));

        assertThat(invalidCommands).allSatisfy(command ->
                assertBusinessError(() -> service.createPaidOrder(command), ErrorCode.ORDER_AMOUNT_INVALID));
        verify(distributionOrderMapper, never()).insert(any(DistributionOrderEntity.class));
    }

    @Test
    void rejectsBlankChannelCodeAndExternalOrderNoWithBadRequest() {
        CreatePaidOrderCommand blankChannel = new CreatePaidOrderCommand(
                "  ", EXT_ORDER_NO, DISTRIBUTOR_ID, null, false, 1000L, 0L,
                List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品", 1, 1000L, null)));
        CreatePaidOrderCommand blankExternal = new CreatePaidOrderCommand(
                CHANNEL, null, DISTRIBUTOR_ID, null, false, 1000L, 0L,
                List.of(new ItemInput("ITEM-1", "SKU-1", null, "商品", 1, 1000L, null)));

        assertBusinessError(() -> service.createPaidOrder(blankChannel), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createPaidOrder(blankExternal), ErrorCode.BAD_REQUEST);
        verify(distributionOrderMapper, never()).insert(any(DistributionOrderEntity.class));
    }

    @Test
    void idempotentReplayReturnsExistingOrderWithoutOutbox() {
        DistributionOrderEntity existing = existingOrder();
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(existing);
        when(orderItemMapper.selectCount(any(QueryWrapper.class))).thenReturn(2L);

        OrderCommandResult result = service.createPaidOrder(normalCommand());

        assertThat(result.orderId()).isEqualTo(ORDER_ID);
        assertThat(result.orderNo()).isEqualTo("ORD-EXISTING");
        assertThat(result.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(result.idempotentReplay()).isTrue();
        verify(distributionOrderMapper, never()).insert(any(DistributionOrderEntity.class));
        verify(orderItemMapper, never()).insert(any(OrderItemEntity.class));
        verify(attributionSnapshotMapper, never()).insert(any(AttributionSnapshotEntity.class));
        verify(attributionSnapshotFacade, never()).snapshotChain(anyLong(), anyLong());
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void fingerprintMismatchThrowsIdempotencyConflict() {
        DistributionOrderEntity existing = existingOrder();
        existing.setTotalPaidAmount(9999L);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO)).thenReturn(existing);
        when(orderItemMapper.selectCount(any(QueryWrapper.class))).thenReturn(2L);

        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.ORDER_IDEMPOTENCY_CONFLICT);
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void fingerprintMismatchOnDistributorOrCommissionableOrItemCountThrowsConflict() {
        DistributionOrderEntity differentDistributor = existingOrder();
        differentDistributor.setDistributorId(99L);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO))
                .thenReturn(differentDistributor);
        when(orderItemMapper.selectCount(any(QueryWrapper.class))).thenReturn(2L);
        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.ORDER_IDEMPOTENCY_CONFLICT);

        DistributionOrderEntity differentCommissionable = existingOrder();
        differentCommissionable.setCommissionableAmount(8000L);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO))
                .thenReturn(differentCommissionable);
        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.ORDER_IDEMPOTENCY_CONFLICT);

        DistributionOrderEntity differentItemCount = existingOrder();
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO))
                .thenReturn(differentItemCount);
        when(orderItemMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);
        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.ORDER_IDEMPOTENCY_CONFLICT);
    }

    @Test
    void nonActiveDistributorRejectionPropagates() {
        stubSetting(true);
        when(attributionSnapshotFacade.snapshotChain(TENANT_ID, DISTRIBUTOR_ID))
                .thenThrow(new BusinessException(ErrorCode.DISTRIBUTOR_NOT_ACTIVE, "直推分销商当前状态不可参与归因"));

        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        verify(distributionOrderMapper, never()).insert(any(DistributionOrderEntity.class));
        verify(attributionSnapshotMapper, never()).insert(any(AttributionSnapshotEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void missingDistributorNotFoundPropagates() {
        stubSetting(true);
        when(attributionSnapshotFacade.snapshotChain(TENANT_ID, DISTRIBUTOR_ID))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在"));

        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.NOT_FOUND);
        verify(distributionOrderMapper, never()).insert(any(DistributionOrderEntity.class));
    }

    @Test
    void concurrentDuplicateKeyReplaysWhenFingerprintMatches() {
        stubSetting(true);
        stubChain();
        when(distributionOrderMapper.insert(any(DistributionOrderEntity.class)))
                .thenThrow(new DuplicateKeyException("dup"));
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO))
                .thenReturn(null, existingOrder());
        when(orderItemMapper.selectCount(any(QueryWrapper.class))).thenReturn(2L);

        OrderCommandResult result = service.createPaidOrder(normalCommand());

        assertThat(result.orderId()).isEqualTo(ORDER_ID);
        assertThat(result.orderNo()).isEqualTo("ORD-EXISTING");
        assertThat(result.idempotentReplay()).isTrue();
        verify(orderItemMapper, never()).insert(any(OrderItemEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void concurrentDuplicateKeyThrowsConflictWhenFingerprintDiffers() {
        stubSetting(true);
        stubChain();
        when(distributionOrderMapper.insert(any(DistributionOrderEntity.class)))
                .thenThrow(new DuplicateKeyException("dup"));
        DistributionOrderEntity existing = existingOrder();
        existing.setTotalPaidAmount(123L);
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO))
                .thenReturn(null, existing);
        when(orderItemMapper.selectCount(any(QueryWrapper.class))).thenReturn(2L);

        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.ORDER_IDEMPOTENCY_CONFLICT);
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void concurrentDuplicateKeyThrowsConflictWhenConcurrentOrderMissing() {
        stubSetting(true);
        stubChain();
        when(distributionOrderMapper.insert(any(DistributionOrderEntity.class)))
                .thenThrow(new DuplicateKeyException("dup"));
        when(distributionOrderMapper.selectByExternalOrderNoForUpdate(CHANNEL, EXT_ORDER_NO))
                .thenReturn(null, (DistributionOrderEntity) null);

        assertBusinessError(() -> service.createPaidOrder(normalCommand()), ErrorCode.ORDER_IDEMPOTENCY_CONFLICT);
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    private DistributionOrderEntity existingOrder() {
        DistributionOrderEntity existing = new DistributionOrderEntity();
        existing.setId(ORDER_ID);
        existing.setTenantId(TENANT_ID);
        existing.setOrderNo("ORD-EXISTING");
        existing.setExternalOrderNo(EXT_ORDER_NO);
        existing.setChannelCode(CHANNEL);
        existing.setDistributorId(DISTRIBUTOR_ID);
        existing.setTotalPaidAmount(10000L);
        existing.setFreightAmount(500L);
        existing.setCommissionableAmount(8500L);
        existing.setRefundedAmount(0L);
        existing.setOrderStatus(OrderStatus.PAID);
        existing.setSettlementHold(false);
        return existing;
    }

    private static ObjectProvider<OutboxEventPublisher> providerOf(OutboxEventPublisher publisher) {
        return new ObjectProvider<>() {
            @Override
            public OutboxEventPublisher getObject() {
                return publisher;
            }

            @Override
            public OutboxEventPublisher getObject(Object... args) {
                return publisher;
            }

            @Override
            public OutboxEventPublisher getIfAvailable() {
                return publisher;
            }

            @Override
            public OutboxEventPublisher getIfUnique() {
                return publisher;
            }

            @Override
            public java.util.Iterator<OutboxEventPublisher> iterator() {
                return List.of(publisher).iterator();
            }

            @Override
            public java.util.stream.Stream<OutboxEventPublisher> stream() {
                return java.util.stream.Stream.of(publisher);
            }
        };
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable action,
                                            ErrorCode expected) {
        assertThatThrownBy(action)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
