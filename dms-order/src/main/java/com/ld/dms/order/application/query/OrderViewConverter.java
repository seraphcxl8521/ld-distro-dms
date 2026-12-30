package com.ld.dms.order.application.query;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.order.domain.AttributionSnapshotEntity;
import com.ld.dms.order.domain.DistributionOrderEntity;
import com.ld.dms.order.domain.OrderItemEntity;
import com.ld.dms.order.domain.ReverseOrderEntity;
import com.ld.dms.order.infrastructure.mapper.OrderItemRowEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 订单实体到只读视图的转换，集中解析归因快照 chain_json。
 */
final class OrderViewConverter {

    private OrderViewConverter() {
    }

    static OrderSummaryView toOrderSummary(DistributionOrderEntity entity) {
        return new OrderSummaryView(
                longValue(entity.getId()),
                entity.getOrderNo(),
                entity.getExternalOrderNo(),
                entity.getChannelCode(),
                longValue(entity.getDistributorId()),
                entity.getBuyerExternalId(),
                entity.getIsSelfPurchase(),
                longValue(entity.getTotalPaidAmount()),
                longValue(entity.getFreightAmount()),
                longValue(entity.getCommissionableAmount()),
                longValue(entity.getRefundedAmount()),
                entity.getOrderStatus(),
                entity.getSettlementHold(),
                entity.getPaidAt(),
                entity.getShippedAt(),
                entity.getReceivedAt(),
                entity.getExpectedSettleAt(),
                entity.getSettledAt(),
                entity.getClosedAt(),
                entity.getCreatedAt());
    }

    static DistributorOrderSummaryView toDistributorSummary(DistributionOrderEntity entity) {
        return new DistributorOrderSummaryView(
                longValue(entity.getId()),
                entity.getOrderNo(),
                entity.getExternalOrderNo(),
                entity.getChannelCode(),
                longValue(entity.getDistributorId()),
                entity.getIsSelfPurchase(),
                longValue(entity.getTotalPaidAmount()),
                longValue(entity.getFreightAmount()),
                longValue(entity.getCommissionableAmount()),
                longValue(entity.getRefundedAmount()),
                entity.getOrderStatus(),
                entity.getSettlementHold(),
                entity.getPaidAt(),
                entity.getShippedAt(),
                entity.getReceivedAt(),
                entity.getExpectedSettleAt(),
                entity.getSettledAt(),
                entity.getClosedAt(),
                entity.getCreatedAt());
    }

    static List<OrderItemRowView> toOrderItemRows(List<OrderItemRowEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(OrderViewConverter::toOrderItemRow).toList();
    }

    static OrderItemRowView toOrderItemRow(OrderItemRowEntity entity) {
        return new OrderItemRowView(
                longValue(entity.getItemId()),
                longValue(entity.getOrderId()),
                entity.getExternalItemId(),
                entity.getExternalSkuId(),
                entity.getExternalCategoryId(),
                entity.getSkuName(),
                intValue(entity.getQuantity()),
                longValue(entity.getPaidAmount()),
                longValue(entity.getCommissionableAmount()),
                intValue(entity.getRefundedQuantity()),
                longValue(entity.getRefundedAmount()),
                entity.getOrderNo(),
                entity.getExternalOrderNo(),
                entity.getChannelCode(),
                longValue(entity.getDistributorId()),
                entity.getOrderStatus(),
                entity.getPaidAt(),
                entity.getShippedAt(),
                entity.getReceivedAt(),
                entity.getSettledAt(),
                entity.getClosedAt(),
                entity.getOrderCreatedAt());
    }

    static List<OrderItemView> toItems(List<OrderItemEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(OrderViewConverter::toItem).toList();
    }

    static OrderItemView toItem(OrderItemEntity entity) {
        return new OrderItemView(
                longValue(entity.getId()),
                longValue(entity.getOrderId()),
                entity.getExternalItemId(),
                entity.getExternalSkuId(),
                entity.getExternalCategoryId(),
                entity.getSkuName(),
                intValue(entity.getQuantity()),
                longValue(entity.getPaidAmount()),
                longValue(entity.getCommissionableAmount()),
                intValue(entity.getRefundedQuantity()),
                longValue(entity.getRefundedAmount()),
                entity.getCreatedAt());
    }

    static List<ReverseOrderSummaryView> toReverseSummaries(List<ReverseOrderEntity> rows,
                                                            Map<Long, Long> distributorByOrderId) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream()
                .map(entity -> toReverseSummary(entity,
                        distributorByOrderId == null
                                ? 0L
                                : distributorByOrderId.getOrDefault(entity.getOrderId(), 0L)))
                .toList();
    }

    static List<ReverseOrderSummaryView> toReverseSummaries(List<ReverseOrderEntity> rows, long distributorId) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(entity -> toReverseSummary(entity, distributorId)).toList();
    }

    static ReverseOrderSummaryView toReverseSummary(ReverseOrderEntity entity, long distributorId) {
        return new ReverseOrderSummaryView(
                longValue(entity.getId()),
                entity.getReverseNo(),
                entity.getExternalReverseNo(),
                longValue(entity.getOrderId()),
                distributorId,
                entity.getReverseType(),
                entity.getStatus(),
                longValue(entity.getRefundAmount()),
                Boolean.TRUE.equals(entity.getHasItemDetail()),
                entity.getAppliedAt(),
                entity.getRefundedAt(),
                entity.getClosedAt(),
                entity.getCreatedAt());
    }

    static AttributionSnapshotView toAttributionSnapshot(AttributionSnapshotEntity entity, ObjectMapper objectMapper) {
        if (entity == null) {
            return null;
        }
        return new AttributionSnapshotView(
                longValue(entity.getId()),
                longValue(entity.getOrderId()),
                longValue(entity.getDirectDistributorId()),
                entity.getSelfPurchaseEnabled(),
                entity.getRuleVersion(),
                parseChain(entity.getChainJson(), objectMapper),
                entity.getCreatedAt());
    }

    private static List<AttributionNodeView> parseChain(String chainJson, ObjectMapper objectMapper) {
        if (chainJson == null || chainJson.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(chainJson);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("归因快照 chain_json 解析失败", e);
        }
        if (root == null || !root.isArray()) {
            throw new IllegalStateException("归因快照 chain_json 必须为数组");
        }
        List<AttributionNodeView> chain = new ArrayList<>();
        for (JsonNode node : root) {
            JsonNode tierIdNode = node.get("tierId");
            chain.add(new AttributionNodeView(
                    node.path("distributorId").asLong(),
                    node.path("level").asInt(),
                    tierIdNode == null || tierIdNode.isNull() ? null : tierIdNode.asLong(),
                    node.path("tierLevel").asInt(),
                    node.hasNonNull("status") ? node.get("status").asText() : null));
        }
        return List.copyOf(chain);
    }

    private static long longValue(Long value) {
        return value == null ? 0L : value;
    }

    private static int intValue(Integer value) {
        return value == null ? 0 : value;
    }
}
