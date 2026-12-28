package com.ld.dms.order.application.command;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.AttributionSnapshotFacade;
import com.ld.dms.distributor.api.AttributionSnapshotFacade.AttributionNode;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents.AttributionNodePayload;
import com.ld.dms.order.api.OrderOutboxEvents.DistributionOrderCreatedPayload;
import com.ld.dms.order.api.OrderOutboxEvents.ItemPayload;
import com.ld.dms.order.domain.AttributionSnapshotEntity;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.OrderNoGenerator;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.infrastructure.mapper.AttributionSnapshotMapper;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import com.ld.dms.order.infrastructure.mapper.OrderItemMapper;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 正向支付落单服务：金额守恒校验、幂等防篡改、归因快照固化与 DistributionOrderCreated 事件发布。
 */
@Service
public class OrderCreationService {

    private final DistributionOrderMapper distributionOrderMapper;
    private final OrderItemMapper orderItemMapper;
    private final AttributionSnapshotMapper attributionSnapshotMapper;
    private final TenantQueryFacade tenantQueryFacade;
    private final AttributionSnapshotFacade attributionSnapshotFacade;
    private final OrderOutboxSupport orderOutboxSupport;
    private final ObjectMapper objectMapper;

    public OrderCreationService(DistributionOrderMapper distributionOrderMapper,
                                OrderItemMapper orderItemMapper,
                                AttributionSnapshotMapper attributionSnapshotMapper,
                                TenantQueryFacade tenantQueryFacade,
                                AttributionSnapshotFacade attributionSnapshotFacade,
                                OrderOutboxSupport orderOutboxSupport,
                                ObjectMapper objectMapper) {
        this.distributionOrderMapper = distributionOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.attributionSnapshotMapper = attributionSnapshotMapper;
        this.tenantQueryFacade = tenantQueryFacade;
        this.attributionSnapshotFacade = attributionSnapshotFacade;
        this.orderOutboxSupport = orderOutboxSupport;
        this.objectMapper = objectMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderCommandResult createPaidOrder(CreatePaidOrderCommand command) {
        long tenantId = TenantContext.requireTenantId();
        ValidatedOrder validated = validate(command);

        DistributionOrderEntity existing = distributionOrderMapper
                .selectByExternalOrderNoForUpdate(command.channelCode(), command.externalOrderNo());
        if (existing != null) {
            return replayOrConflict(existing, command, validated);
        }

        TenantSettingSnapshot setting = tenantQueryFacade.getTenantSetting(tenantId);
        boolean selfPurchaseEnabled = setting != null && setting.selfPurchaseCommission();
        List<AttributionNode> chain = attributionSnapshotFacade
                .snapshotChain(tenantId, command.directDistributorId());
        List<AttributionNodePayload> chainPayloads = chain == null
                ? List.of()
                : chain.stream().map(OrderCreationService::toAttributionPayload).toList();

        LocalDateTime now = LocalDateTime.now();
        boolean isSelfPurchase = Boolean.TRUE.equals(command.isSelfPurchase());
        DistributionOrderEntity order = new DistributionOrderEntity();
        order.setTenantId(tenantId);
        order.setOrderNo(OrderNoGenerator.generateOrderNo());
        order.setExternalOrderNo(command.externalOrderNo());
        order.setChannelCode(command.channelCode());
        order.setDistributorId(command.directDistributorId());
        order.setBuyerExternalId(command.buyerExternalId());
        order.setIsSelfPurchase(isSelfPurchase);
        order.setTotalPaidAmount(command.totalPaidAmount());
        order.setFreightAmount(command.freightAmount());
        order.setCommissionableAmount(validated.commissionableAmount());
        order.setRefundedAmount(0L);
        order.setOrderStatus(OrderStatus.PAID);
        order.setSettlementHold(false);
        order.setPaidAt(command.paidAt() == null ? now : command.paidAt());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        try {
            distributionOrderMapper.insert(order);
        } catch (DuplicateKeyException e) {
            DistributionOrderEntity concurrent = distributionOrderMapper
                    .selectByExternalOrderNoForUpdate(command.channelCode(), command.externalOrderNo());
            if (concurrent != null) {
                return replayOrConflict(concurrent, command, validated);
            }
            throw new BusinessException(ErrorCode.ORDER_IDEMPOTENCY_CONFLICT, "外部订单号并发落单冲突");
        }

        List<ItemPayload> itemPayloads = new ArrayList<>(validated.items().size());
        for (ResolvedItem resolved : validated.items()) {
            ItemInput input = resolved.input();
            OrderItemEntity item = new OrderItemEntity();
            item.setTenantId(tenantId);
            item.setOrderId(order.getId());
            item.setExternalItemId(input.externalItemId());
            item.setExternalSkuId(input.externalSkuId());
            item.setExternalCategoryId(input.externalCategoryId());
            item.setSkuName(input.skuName());
            item.setQuantity(input.quantity());
            item.setPaidAmount(input.paidAmount());
            item.setCommissionableAmount(resolved.commissionableAmount());
            item.setRefundedQuantity(0);
            item.setRefundedAmount(0L);
            item.setCreatedAt(now);
            item.setUpdatedAt(now);
            orderItemMapper.insert(item);
            itemPayloads.add(new ItemPayload(
                    item.getId(),
                    input.externalItemId(),
                    input.externalSkuId(),
                    input.externalCategoryId(),
                    input.skuName(),
                    input.quantity(),
                    input.paidAmount(),
                    resolved.commissionableAmount()));
        }

        AttributionSnapshotEntity snapshot = new AttributionSnapshotEntity();
        snapshot.setTenantId(tenantId);
        snapshot.setOrderId(order.getId());
        snapshot.setDirectDistributorId(command.directDistributorId());
        snapshot.setSelfPurchaseEnabled(selfPurchaseEnabled);
        snapshot.setRuleVersion(null);
        snapshot.setChainJson(serializeChain(chainPayloads));
        snapshot.setCreatedAt(now);
        snapshot.setUpdatedAt(now);
        attributionSnapshotMapper.insert(snapshot);

        DistributionOrderCreatedPayload payload = new DistributionOrderCreatedPayload(
                tenantId,
                order.getId(),
                order.getOrderNo(),
                command.externalOrderNo(),
                command.channelCode(),
                command.directDistributorId(),
                isSelfPurchase,
                selfPurchaseEnabled,
                command.totalPaidAmount(),
                command.freightAmount(),
                validated.commissionableAmount(),
                itemPayloads,
                chainPayloads,
                now);
        orderOutboxSupport.publishOrderCreated(payload);
        return new OrderCommandResult(order.getId(), order.getOrderNo(), OrderStatus.PAID, false);
    }

    private ValidatedOrder validate(CreatePaidOrderCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "订单命令不能为空");
        }
        if (isBlank(command.channelCode())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "channelCode 不能为空");
        }
        if (isBlank(command.externalOrderNo())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "externalOrderNo 不能为空");
        }
        if (command.freightAmount() < 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "freightAmount 不能为负");
        }
        if (command.totalPaidAmount() < 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "totalPaidAmount 不能为负");
        }
        List<ItemInput> items = command.items();
        if (items == null || items.isEmpty()) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单行不能为空");
        }
        Set<String> itemIds = new HashSet<>();
        List<ResolvedItem> resolvedItems = new ArrayList<>(items.size());
        long itemsPaidSum = 0L;
        long commissionableSum = 0L;
        for (ItemInput item : items) {
            if (item == null) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单行不能为空");
            }
            if (isBlank(item.externalItemId())) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "externalItemId 不能为空");
            }
            if (!itemIds.add(item.externalItemId())) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "externalItemId 重复: " + item.externalItemId());
            }
            if (item.quantity() <= 0) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "quantity 必须大于 0");
            }
            if (item.paidAmount() < 0) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "paidAmount 不能为负");
            }
            long itemCommissionable = item.commissionableAmount() == null
                    ? item.paidAmount() : item.commissionableAmount();
            if (itemCommissionable < 0 || itemCommissionable > item.paidAmount()) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "commissionableAmount 须在 0 与订单行 paidAmount 之间");
            }
            itemsPaidSum = addExact(itemsPaidSum, item.paidAmount());
            commissionableSum = addExact(commissionableSum, itemCommissionable);
            resolvedItems.add(new ResolvedItem(item, itemCommissionable));
        }
        if (addExact(itemsPaidSum, command.freightAmount()) != command.totalPaidAmount()) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                    "订单行实付合计加运费不等于订单实付总额");
        }
        if (commissionableSum <= 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单可分润金额必须大于 0");
        }
        return new ValidatedOrder(resolvedItems, commissionableSum);
    }

    private OrderCommandResult replayOrConflict(DistributionOrderEntity existing,
                                                CreatePaidOrderCommand command,
                                                ValidatedOrder validated) {
        if (!matchesFingerprint(existing, command, validated)) {
            throw new BusinessException(ErrorCode.ORDER_IDEMPOTENCY_CONFLICT, "外部订单号重复且核心信息不一致");
        }
        return new OrderCommandResult(existing.getId(), existing.getOrderNo(), existing.getOrderStatus(), true);
    }

    private boolean matchesFingerprint(DistributionOrderEntity existing,
                                       CreatePaidOrderCommand command,
                                       ValidatedOrder validated) {
        if (!Objects.equals(existing.getDistributorId(), command.directDistributorId())
                || !Objects.equals(existing.getTotalPaidAmount(), command.totalPaidAmount())
                || !Objects.equals(existing.getCommissionableAmount(), validated.commissionableAmount())) {
            return false;
        }
        Long count = orderItemMapper.selectCount(new QueryWrapper<OrderItemEntity>()
                .eq("order_id", existing.getId()));
        long existingItemCount = count == null ? 0L : count;
        return existingItemCount == command.items().size();
    }

    private static AttributionNodePayload toAttributionPayload(AttributionNode node) {
        return new AttributionNodePayload(
                node.distributorId(),
                node.level(),
                node.tierId(),
                node.tierLevel(),
                node.status() == null ? null : node.status().name());
    }

    private String serializeChain(List<AttributionNodePayload> chainPayloads) {
        try {
            return objectMapper.writeValueAsString(chainPayloads);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("归因链快照序列化失败", e);
        }
    }

    private static long addExact(long a, long b) {
        try {
            return Math.addExact(a, b);
        } catch (ArithmeticException e) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单金额溢出");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record ResolvedItem(ItemInput input, long commissionableAmount) {
    }

    private record ValidatedOrder(List<ResolvedItem> items, long commissionableAmount) {
    }
}
