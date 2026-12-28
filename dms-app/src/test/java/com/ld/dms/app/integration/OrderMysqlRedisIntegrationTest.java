package com.ld.dms.app.integration;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.scheduler.OrderSettlementScheduler;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.order.api.OrderCommandFacade;
import com.ld.dms.order.api.OrderCommandFacade.ApplyReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CloseReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderReceivedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderShippedCommand;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderCommandFacade.RefundReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ReverseItemInput;
import com.ld.dms.order.api.OrderCommandFacade.ReverseOrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.application.query.DistributorOrderDetailView;
import com.ld.dms.order.application.query.DistributorOrderListQuery;
import com.ld.dms.order.application.query.DistributorOrderQueryService;
import com.ld.dms.order.application.query.DistributorOrderSummaryView;
import com.ld.dms.order.application.query.OrderDetailView;
import com.ld.dms.order.application.query.OrderItemView;
import com.ld.dms.order.application.query.ReverseOrderSummaryView;
import com.ld.dms.order.application.query.TenantOrderListQuery;
import com.ld.dms.order.application.query.TenantOrderQueryService;
import com.ld.dms.order.application.query.TenantReverseOrderListQuery;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.application.platform.UpdateTenantSettingCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 订单模块真实 MySQL 8.0 + Redis 端到端集成测试（对应设计文档 010 验收场景 1-5）。
 * 由 {@code make verify-integration} 触发（依赖 {@code make demo-up} 拉起的本地容器）。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dms.order.settlement-scan-delay-ms=3600000",
                "dms.order.settlement-scan-initial-delay-ms=3600000"
        })
class OrderMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "InitPass1";
    private static final String CHANNEL = "MALL";

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private OrderCommandFacade orderCommandFacade;

    @Autowired
    private TenantOrderQueryService tenantOrderQueryService;

    @Autowired
    private DistributorOrderQueryService distributorOrderQueryService;

    @Autowired
    private OrderSettlementScheduler orderSettlementScheduler;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private final List<Long> createdTenantIds = new ArrayList<>();
    private final Map<Long, String> tenantCodes = new HashMap<>();
    private SaTokenContext previousSaTokenContext;

    @BeforeEach
    void setUp() {
        previousSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
    }

    @AfterEach
    void cleanUp() {
        SaTokenContextForThreadLocalStaff.clearModelBox();
        SaManager.setSaTokenContext(previousSaTokenContext);
        TenantContext.clear();
        for (Long tenantId : createdTenantIds) {
            jdbcTemplate.update("DELETE FROM ord_reverse_order WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM ord_attribution_snapshot WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM ord_order_item WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM ord_distribution_order WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM dst_tier_change_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM dst_reparent_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM dst_distributor WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM dst_tier WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cmn_event_consume_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cmn_outbox_event WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_user_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_user WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_tenant_setting WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_tenant WHERE id = ?", tenantId);
            redisTemplate.delete(List.of(
                    "dms:iam:tenant:id:" + tenantId,
                    "dms:iam:tenant:code:" + tenantCodes.getOrDefault(tenantId, ""),
                    "dms:iam:tenant:setting:" + tenantId));
        }
        createdTenantIds.clear();
        tenantCodes.clear();
    }

    @Test
    void scenario1ForwardOrderCreationAttributionSnapshotIdempotencyAndOutbox() throws Exception {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("O1_" + suffix, true, 7);

        TierView t1 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        TierView t2 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T2", "二级", 2, null)));
        TierView t3 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T3", "三级", 3, null)));
        DistributorDetailView a = createDist(tenantId, "1380001" + uniqueDigits4(), null, t1.id());
        DistributorDetailView b = createDist(tenantId, "1380002" + uniqueDigits4(), a.id(), t2.id());
        DistributorDetailView c = createDist(tenantId, "1380003" + uniqueDigits4(), b.id(), t3.id());
        inTenant(tenantId, () -> {
            tenantDistributorService.freeze(b.id(), "风控", OPERATOR_ID, CLIENT_IP);
            return null;
        });

        String extOrderNo = "EXT-S1-" + suffix;
        CreatePaidOrderCommand cmd = new CreatePaidOrderCommand(
                CHANNEL, extOrderNo, c.id(), "BUYER-S1", true, 10000L, 500L,
                List.of(
                        new ItemInput("ITEM-1", "SKU-1", "CAT-1", "商品一", 2, 6000L, 5000L),
                        new ItemInput("ITEM-2", "SKU-2", null, "商品二", 1, 3500L, null)));

        OrderCommandResult created = inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(cmd));
        assertThat(created.idempotentReplay()).isFalse();
        assertThat(created.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(created.orderNo()).startsWith("ORD");
        long orderId = created.orderId();

        Map<String, Object> orderRow = jdbcTemplate.queryForMap(
                "SELECT * FROM ord_distribution_order WHERE tenant_id = ? AND id = ?", tenantId, orderId);
        assertThat(((Number) orderRow.get("total_paid_amount")).longValue()).isEqualTo(10000L);
        assertThat(((Number) orderRow.get("freight_amount")).longValue()).isEqualTo(500L);
        assertThat(((Number) orderRow.get("commissionable_amount")).longValue()).isEqualTo(8500L);
        assertThat(orderRow.get("order_status")).isEqualTo("PAID");
        assertThat(longVal(orderRow.get("is_self_purchase"))).isEqualTo(1L);
        assertThat(orderRow.get("buyer_external_id")).isEqualTo("BUYER-S1");

        List<Map<String, Object>> itemRows = jdbcTemplate.queryForList(
                "SELECT * FROM ord_order_item WHERE tenant_id = ? AND order_id = ? ORDER BY external_item_id",
                tenantId, orderId);
        assertThat(itemRows).hasSize(2);
        assertThat(((Number) itemRows.get(0).get("commissionable_amount")).longValue()).isEqualTo(5000L);
        assertThat(((Number) itemRows.get(1).get("commissionable_amount")).longValue()).isEqualTo(3500L);

        Map<String, Object> snapshotRow = jdbcTemplate.queryForMap(
                "SELECT * FROM ord_attribution_snapshot WHERE tenant_id = ? AND order_id = ?", tenantId, orderId);
        assertThat(longVal(snapshotRow.get("self_purchase_enabled"))).isEqualTo(1L);
        assertThat(snapshotRow.get("rule_version")).isNull();
        assertThat(((Number) snapshotRow.get("direct_distributor_id")).longValue()).isEqualTo(c.id());
        JsonNode chain = readJson(snapshotRow.get("chain_json"));
        assertThat(chain.size()).isEqualTo(3);
        assertThat(chain.get(0).get("distributorId").asLong()).isEqualTo(c.id());
        assertThat(chain.get(0).get("level").asInt()).isZero();
        assertThat(chain.get(0).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(chain.get(1).get("distributorId").asLong()).isEqualTo(b.id());
        assertThat(chain.get(1).get("level").asInt()).isEqualTo(1);
        assertThat(chain.get(1).get("status").asText()).isEqualTo("FROZEN");
        assertThat(chain.get(2).get("distributorId").asLong()).isEqualTo(a.id());
        assertThat(chain.get(2).get("level").asInt()).isEqualTo(2);

        List<Map<String, Object>> outboxRows = jdbcTemplate.queryForList(
                "SELECT * FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_type = ? AND aggregate_id = ? AND event_type = ?",
                tenantId, OrderOutboxEvents.AGGREGATE_TYPE_ORDER, orderId,
                OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED);
        assertThat(outboxRows).hasSize(1);
        JsonNode payload = readJson(outboxRows.get(0).get("payload_json"));
        assertThat(payload.get("selfPurchaseEnabled").asBoolean()).isTrue();
        assertThat(payload.get("attributionChain").size()).isEqualTo(3);
        assertThat(payload.get("attributionChain").get(1).get("status").asText()).isEqualTo("FROZEN");

        // 0 元可分润拒单
        CreatePaidOrderCommand zeroCommission = new CreatePaidOrderCommand(
                CHANNEL, "EXT-ZERO-" + suffix, c.id(), "BUYER-0", false, 1000L, 0L,
                List.of(new ItemInput("Z-1", "SKU-Z", null, "赠品", 1, 1000L, 0L)));
        assertBusinessError(
                () -> inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(zeroCommission)),
                ErrorCode.ORDER_AMOUNT_INVALID);

        // 非 ACTIVE 直推分销商拒单
        CreatePaidOrderCommand frozenDistributor = new CreatePaidOrderCommand(
                CHANNEL, "EXT-FROZEN-" + suffix, b.id(), "BUYER-F", false, 1000L, 0L,
                List.of(new ItemInput("F-1", "SKU-F", null, "商品", 1, 1000L, null)));
        assertBusinessError(
                () -> inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(frozenDistributor)),
                ErrorCode.DISTRIBUTOR_NOT_ACTIVE);

        // 同外部单号幂等重放（不重复写 Outbox）
        OrderCommandResult replay = inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(cmd));
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.orderId()).isEqualTo(orderId);
        assertThat(replay.orderNo()).isEqualTo(created.orderNo());
        Integer outboxCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_type = ? AND aggregate_id = ? AND event_type = ?",
                Integer.class, tenantId, OrderOutboxEvents.AGGREGATE_TYPE_ORDER, orderId,
                OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED);
        assertThat(outboxCount).isEqualTo(1);

        // 指纹不一致冲突 40904
        CreatePaidOrderCommand tampered = new CreatePaidOrderCommand(
                CHANNEL, extOrderNo, c.id(), "BUYER-S1", true, 9999L, 500L,
                List.of(
                        new ItemInput("ITEM-1", "SKU-1", "CAT-1", "商品一", 2, 6000L, 5000L),
                        new ItemInput("ITEM-2", "SKU-2", null, "商品二", 1, 3499L, null)));
        assertBusinessError(
                () -> inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(tampered)),
                ErrorCode.ORDER_IDEMPOTENCY_CONFLICT);
    }

    @Test
    void scenario2FulfillmentStateMachineSkipStaleFreezeAndDirectComplete() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("O2_" + suffix, false, 7);
        TierView t1 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView dist = createDist(tenantId, "1390001" + uniqueDigits4(), null, t1.id());

        // PAID -> RECEIVED 跳级，并按租户 T+N 固化 expected_settle_at
        String extSkip = "EXT-S2-SKIP-" + suffix;
        long orderSkip = createOrder(tenantId, extSkip, dist.id(), 8000L, 0L,
                List.of(new ItemInput("I-1", "SKU-1", null, "商品1", 1, 8000L, null)));
        OrderCommandResult received = inTenant(tenantId, () ->
                orderCommandFacade.markReceived(new MarkOrderReceivedCommand(CHANNEL, extSkip)));
        assertThat(received.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(received.idempotentReplay()).isFalse();
        Map<String, Object> beforeSettingChange = jdbcTemplate.queryForMap(
                "SELECT received_at, expected_settle_at FROM ord_distribution_order WHERE tenant_id = ? AND id = ?",
                tenantId, orderSkip);
        LocalDateTime firstExpected = toLocalDateTime(beforeSettingChange.get("expected_settle_at"));
        LocalDateTime receivedAt = toLocalDateTime(beforeSettingChange.get("received_at"));
        assertThat(firstExpected).isEqualTo(receivedAt.plusDays(7));

        // 修改租户 T+N 不回溯修改 expected_settle_at
        platformTenantService.updateTenantSetting(tenantId,
                new UpdateTenantSettingCommand(false, false, 30, 2, 0L, 0, 0L), OPERATOR_ID, CLIENT_IP);
        OrderCommandResult staleShipped = inTenant(tenantId, () ->
                orderCommandFacade.markShipped(new MarkOrderShippedCommand(CHANNEL, extSkip)));
        assertThat(staleShipped.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(staleShipped.idempotentReplay()).isTrue();
        LocalDateTime afterSettingChange = toLocalDateTime(jdbcTemplate.queryForObject(
                "SELECT expected_settle_at FROM ord_distribution_order WHERE tenant_id = ? AND id = ?",
                Object.class, tenantId, orderSkip));
        assertThat(afterSettingChange).isEqualTo(firstExpected);

        // 无 PROCESSING 逆向单时 markCompleted 立即结算并写入 Settlement Outbox
        String extDirect = "EXT-S2-DIRECT-" + suffix;
        long orderDirect = createOrder(tenantId, extDirect, dist.id(), 6000L, 0L,
                List.of(new ItemInput("I-2", "SKU-2", null, "商品2", 1, 6000L, null)));
        OrderCommandResult completed = inTenant(tenantId, () ->
                orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, extDirect)));
        assertThat(completed.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        assertThat(completed.idempotentReplay()).isFalse();
        List<Map<String, Object>> settledOutbox = jdbcTemplate.queryForList(
                "SELECT * FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_type = ? AND aggregate_id = ? AND event_type = ?",
                tenantId, OrderOutboxEvents.AGGREGATE_TYPE_ORDER, orderDirect,
                OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        assertThat(settledOutbox).hasSize(1);
        JsonNode settledPayload = readJson(settledOutbox.get(0).get("payload_json"));
        assertThat(settledPayload.get("netSettledAmount").asLong()).isEqualTo(6000L);

        // 存在 PROCESSING 逆向单时 markCompleted 挂起且不结算
        String extHold = "EXT-S2-HOLD-" + suffix;
        long orderHold = createOrder(tenantId, extHold, dist.id(), 7000L, 0L,
                List.of(new ItemInput("I-3", "SKU-3", null, "商品3", 1, 7000L, null)));
        inTenant(tenantId, () -> orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, extHold, "REV-S2-HOLD-" + suffix, ReverseType.REFUND_ONLY, 2000L, null)));
        OrderCommandResult completedWithHold = inTenant(tenantId, () ->
                orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, extHold)));
        assertThat(completedWithHold.orderStatus()).isEqualTo(OrderStatus.RECEIVED);
        Map<String, Object> holdRow = jdbcTemplate.queryForMap(
                "SELECT settlement_hold, expected_settle_at FROM ord_distribution_order WHERE tenant_id = ? AND id = ?",
                tenantId, orderHold);
        assertThat(longVal(holdRow.get("settlement_hold"))).isEqualTo(1L);
        LocalDateTime expectedHold = toLocalDateTime(holdRow.get("expected_settle_at"));
        assertThat(expectedHold).isBeforeOrEqualTo(LocalDateTime.now().plusSeconds(5));
        Integer holdSettledOutbox = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_type = ? AND aggregate_id = ? AND event_type = ?",
                Integer.class, tenantId, OrderOutboxEvents.AGGREGATE_TYPE_ORDER, orderHold,
                OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        assertThat(holdSettledOutbox).isZero();
    }

    @Test
    void scenario3ReverseThreeStateAllocationFollowUpAndClosedVsSettled() throws Exception {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("O3_" + suffix, false, 7);
        TierView t1 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView dist = createDist(tenantId, "1370001" + uniqueDigits4(), null, t1.id());

        // 多 SKU 订单：commissionable = 5000 + 3000 + 2000 = 10000
        String extOrder = "EXT-S3-" + suffix;
        long orderId = createOrder(tenantId, extOrder, dist.id(), 10000L, 0L, List.of(
                new ItemInput("I-1", "SKU-1", null, "商品1", 2, 5000L, 5000L),
                new ItemInput("I-2", "SKU-2", null, "商品2", 3, 3000L, 3000L),
                new ItemInput("I-3", "SKU-3", null, "商品3", 5, 2000L, 2000L)));
        List<Map<String, Object>> items = jdbcTemplate.queryForList(
                "SELECT id, external_item_id, commissionable_amount FROM ord_order_item "
                        + "WHERE tenant_id = ? AND order_id = ? ORDER BY id ASC", tenantId, orderId);
        Map<String, Long> idByExt = new HashMap<>();
        for (Map<String, Object> row : items) {
            idByExt.put(String.valueOf(row.get("external_item_id")), ((Number) row.get("id")).longValue());
        }
        long item1 = idByExt.get("I-1");
        long item2 = idByExt.get("I-2");
        long item3 = idByExt.get("I-3");

        // 跳过 PROCESSING 直达 REFUNDED，无行明细整单退款 T=3333：
        // rem = (5000,3000,2000), S=10000 -> floor=(1666,999,666)=3331, delta=2
        // 尾差按 rem_i DESC + order_item_id ASC 依次补 min(delta, space)：id=1 得 2 -> (1668,999,666)
        String extWhole = "EXT-S3-WHOLE-" + suffix;
        ReverseOrderCommandResult whole = inTenant(tenantId, () ->
                orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                        CHANNEL, extOrder, extWhole, ReverseType.REFUND_ONLY, 3333L, null)));
        assertThat(whole.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(whole.idempotentReplay()).isFalse();

        List<Map<String, Object>> itemAfterWhole = jdbcTemplate.queryForList(
                "SELECT id, refunded_amount, refunded_quantity FROM ord_order_item WHERE order_id = ? ORDER BY id",
                orderId);
        Map<Long, Long> refundedByItem = new HashMap<>();
        for (Map<String, Object> row : itemAfterWhole) {
            refundedByItem.put(((Number) row.get("id")).longValue(), ((Number) row.get("refunded_amount")).longValue());
            assertThat(((Number) row.get("refunded_quantity")).intValue()).isZero();
        }
        // 严格按 (T * rem_i) / S 向下取整 + rem_i DESC, order_item_id ASC 补尾差
        assertThat(refundedByItem.get(item1)).isEqualTo(1668L);
        assertThat(refundedByItem.get(item2)).isEqualTo(999L);
        assertThat(refundedByItem.get(item3)).isEqualTo(666L);
        Map<String, Object> wholeReverse = jdbcTemplate.queryForMap(
                "SELECT * FROM ord_reverse_order WHERE tenant_id = ? AND external_reverse_no = ?",
                tenantId, extWhole);
        assertThat(longVal(wholeReverse.get("has_item_detail"))).isZero();
        JsonNode wholeAllocations = readJson(wholeReverse.get("items_json"));
        long wholeAllocSum = 0L;
        for (JsonNode node : wholeAllocations) {
            long allocated = node.get("refundAmount").asLong();
            wholeAllocSum += allocated;
            long oid = node.get("orderItemId").asLong();
            assertThat(allocated).isEqualTo(refundedByItem.get(oid));
        }
        assertThat(wholeAllocSum).isEqualTo(3333L);
        Integer wholeOutbox = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_type = ? AND aggregate_id = ? AND event_type = ?",
                Integer.class, tenantId, OrderOutboxEvents.AGGREGATE_TYPE_ORDER, orderId,
                OrderOutboxEvents.REVERSE_ORDER_REFUNDED);
        assertThat(wholeOutbox).isEqualTo(1);

        // 带行明细部分退款：item1 剩余可退 3332（已退1668），item2 剩余 2001，item3 剩余 1334
        // 先校验超退金额 42208 与超退数量 42209
        assertBusinessError(() -> inTenant(tenantId, () -> orderCommandFacade.refundReverseOrder(
                        new RefundReverseOrderCommand(CHANNEL, extOrder, "REV-S3-EXCEED-AMT-" + suffix,
                                ReverseType.RETURN_REFUND, 3333L,
                                List.of(new ReverseItemInput(null, item1, 3333L, 1))))),
                ErrorCode.REVERSE_AMOUNT_EXCEEDED);
        assertBusinessError(() -> inTenant(tenantId, () -> orderCommandFacade.refundReverseOrder(
                        new RefundReverseOrderCommand(CHANNEL, extOrder, "REV-S3-EXCEED-QTY-" + suffix,
                                ReverseType.RETURN_REFUND, 1000L,
                                List.of(new ReverseItemInput("I-1", null, 1000L, 3))))),
                ErrorCode.REVERSE_QUANTITY_EXCEEDED);

        // 合法带行明细部分退 item1 1000，数量 1
        String extDetail = "EXT-S3-DETAIL-" + suffix;
        ReverseOrderCommandResult detail = inTenant(tenantId, () ->
                orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                        CHANNEL, extOrder, extDetail, ReverseType.RETURN_REFUND, 1000L,
                        List.of(new ReverseItemInput("I-1", null, 1000L, 1)))));
        assertThat(detail.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        Map<String, Object> item1Row = jdbcTemplate.queryForMap(
                "SELECT refunded_amount, refunded_quantity FROM ord_order_item WHERE id = ?", item1);
        assertThat(((Number) item1Row.get("refunded_amount")).longValue())
                .isEqualTo(refundedByItem.get(item1) + 1000L);
        assertThat(((Number) item1Row.get("refunded_quantity")).intValue()).isEqualTo(1);

        // 未结算前全额退完 -> CLOSED，且不发 DistributionOrderSettled
        String extRemain = "EXT-S3-CLOSE-" + suffix;
        long remaining = 10000L - 4333L;
        ReverseOrderCommandResult closed = inTenant(tenantId, () ->
                orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                        CHANNEL, extOrder, extRemain, ReverseType.REFUND_ONLY, remaining, null)));
        assertThat(closed.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(closed.orderStatus()).isEqualTo(OrderStatus.CLOSED);
        Map<String, Object> closedOrder = jdbcTemplate.queryForMap(
                "SELECT order_status, refunded_amount, settlement_hold FROM ord_distribution_order WHERE id = ?",
                orderId);
        assertThat(closedOrder.get("order_status")).isEqualTo("CLOSED");
        assertThat(((Number) closedOrder.get("refunded_amount")).longValue()).isEqualTo(10000L);
        assertThat(longVal(closedOrder.get("settlement_hold"))).isZero();
        Integer settledOutboxForClosed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_type = ? AND aggregate_id = ? AND event_type = ?",
                Integer.class, tenantId, OrderOutboxEvents.AGGREGATE_TYPE_ORDER, orderId,
                OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        assertThat(settledOutboxForClosed).isZero();

        // 已结算后全退：主状态保持 SETTLED，事件 orderWasSettled = true
        String extSettled = "EXT-S3-SETTLED-" + suffix;
        long settledOrderId = createOrder(tenantId, extSettled, dist.id(), 4000L, 0L,
                List.of(new ItemInput("S-1", "SKU-S", null, "商品S", 1, 4000L, null)));
        inTenant(tenantId, () ->
                orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, extSettled)));
        String extSettledRefund = "EXT-S3-SETTLED-REFUND-" + suffix;
        ReverseOrderCommandResult settledRefund = inTenant(tenantId, () ->
                orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                        CHANNEL, extSettled, extSettledRefund, ReverseType.REFUND_ONLY, 4000L, null)));
        assertThat(settledRefund.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(settledRefund.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        Map<String, Object> settledRefundOutbox = jdbcTemplate.queryForMap(
                "SELECT payload_json FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_id = ? AND event_type = ? "
                        + "ORDER BY id DESC LIMIT 1",
                tenantId, settledOrderId, OrderOutboxEvents.REVERSE_ORDER_REFUNDED);
        JsonNode settledRefundPayload = readJson(settledRefundOutbox.get("payload_json"));
        assertThat(settledRefundPayload.get("orderWasSettled").asBoolean()).isTrue();
    }

    @Test
    void scenario4HoldReleaseImmediateSettleAndSchedulerCrossTenant() throws Exception {
        String suffix = uniqueSuffix();
        long tenantA = createTenant("O4A_" + suffix, false, 7);
        long tenantB = createTenant("O4B_" + suffix, false, 7);
        TierView tierA = inTenant(tenantA, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        TierView tierB = inTenant(tenantB, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView distA = createDist(tenantA, "1360001" + uniqueDigits4(), null, tierA.id());
        DistributorDetailView distB = createDist(tenantB, "1360002" + uniqueDigits4(), null, tierB.id());

        // 场景 4a：RECEIVED + expected_settle_at <= now，两笔 PROCESSING 逆向单
        String extHold = "EXT-S4-HOLD-" + suffix;
        long holdOrderId = createOrder(tenantA, extHold, distA.id(), 10000L, 0L,
                List.of(new ItemInput("H-1", "SKU-H", null, "商品H", 1, 10000L, null)));
        inTenant(tenantA, () ->
                orderCommandFacade.markReceived(new MarkOrderReceivedCommand(CHANNEL, extHold)));
        jdbcTemplate.update(
                "UPDATE ord_distribution_order SET expected_settle_at = ? WHERE tenant_id = ? AND id = ?",
                LocalDateTime.now().minusMinutes(5), tenantA, holdOrderId);
        inTenant(tenantA, () -> {
            orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                    CHANNEL, extHold, "REV-H1-" + suffix, ReverseType.REFUND_ONLY, 1000L, null));
            orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                    CHANNEL, extHold, "REV-H2-" + suffix, ReverseType.REFUND_ONLY, 2000L, null));
            return null;
        });
        // 关闭第一笔仍保持 hold
        ReverseOrderCommandResult firstClosed = inTenant(tenantA, () ->
                orderCommandFacade.closeReverseOrder(new CloseReverseOrderCommand(
                        CHANNEL, extHold, "REV-H1-" + suffix)));
        assertThat(firstClosed.status()).isEqualTo(ReverseOrderStatus.CLOSED);
        Map<String, Object> stillHeld = jdbcTemplate.queryForMap(
                "SELECT order_status, settlement_hold FROM ord_distribution_order WHERE id = ?", holdOrderId);
        assertThat(stillHeld.get("order_status")).isEqualTo("RECEIVED");
        assertThat(longVal(stillHeld.get("settlement_hold"))).isEqualTo(1L);

        // 退款关闭第二笔 -> 解除 hold 并立即结算
        ReverseOrderCommandResult secondRefunded = inTenant(tenantA, () ->
                orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                        CHANNEL, extHold, "REV-H2-" + suffix, ReverseType.REFUND_ONLY, 2000L, null)));
        assertThat(secondRefunded.status()).isEqualTo(ReverseOrderStatus.REFUNDED);
        assertThat(secondRefunded.orderStatus()).isEqualTo(OrderStatus.SETTLED);
        Map<String, Object> settledHold = jdbcTemplate.queryForMap(
                "SELECT order_status, settlement_hold, refunded_amount FROM ord_distribution_order WHERE id = ?",
                holdOrderId);
        assertThat(settledHold.get("order_status")).isEqualTo("SETTLED");
        assertThat(longVal(settledHold.get("settlement_hold"))).isZero();
        Map<String, Object> holdSettledOutbox = jdbcTemplate.queryForMap(
                "SELECT payload_json FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_id = ? AND event_type = ? "
                        + "ORDER BY id DESC LIMIT 1",
                tenantA, holdOrderId, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        JsonNode holdPayload = readJson(holdSettledOutbox.get("payload_json"));
        assertThat(holdPayload.get("commissionableAmount").asLong()).isEqualTo(10000L);
        assertThat(holdPayload.get("refundedAmount").asLong()).isEqualTo(2000L);
        assertThat(holdPayload.get("netSettledAmount").asLong()).isEqualTo(8000L);

        // 场景 4b：两个租户各有到期 RECEIVED 订单，定时任务跨租户结算且清理 TenantContext
        String extA2 = "EXT-S4-SCAN-A-" + suffix;
        String extB2 = "EXT-S4-SCAN-B-" + suffix;
        long scanOrderA = createOrder(tenantA, extA2, distA.id(), 5000L, 0L,
                List.of(new ItemInput("SA-1", "SKU-SA", null, "商品SA", 1, 5000L, null)));
        long scanOrderB = createOrder(tenantB, extB2, distB.id(), 7000L, 0L,
                List.of(new ItemInput("SB-1", "SKU-SB", null, "商品SB", 1, 7000L, null)));
        inTenant(tenantA, () ->
                orderCommandFacade.markReceived(new MarkOrderReceivedCommand(CHANNEL, extA2)));
        inTenant(tenantB, () ->
                orderCommandFacade.markReceived(new MarkOrderReceivedCommand(CHANNEL, extB2)));
        jdbcTemplate.update("UPDATE ord_distribution_order SET expected_settle_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(10), scanOrderA);
        jdbcTemplate.update("UPDATE ord_distribution_order SET expected_settle_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(10), scanOrderB);

        TenantContext.clear();
        jdbcTemplate.update("DELETE FROM shedlock WHERE name = ?", "dms:order:settle-scan");
        Integer settledCount = orderSettlementScheduler.scanAndSettleDueOrders();
        assertThat(settledCount).isGreaterThanOrEqualTo(2);
        assertThat(TenantContext.getTenantId()).isNull();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_status FROM ord_distribution_order WHERE id = ?", String.class, scanOrderA))
                .isEqualTo("SETTLED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_status FROM ord_distribution_order WHERE id = ?", String.class, scanOrderB))
                .isEqualTo("SETTLED");
        List<Map<String, Object>> outboxA = jdbcTemplate.queryForList(
                "SELECT payload_json FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_id = ? AND event_type = ?",
                tenantA, scanOrderA, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        List<Map<String, Object>> outboxB = jdbcTemplate.queryForList(
                "SELECT payload_json FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_id = ? AND event_type = ?",
                tenantB, scanOrderB, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED);
        assertThat(outboxA).hasSize(1);
        assertThat(outboxB).hasSize(1);
        assertThat(readJson(outboxA.get(0).get("payload_json")).get("tenantId").asLong()).isEqualTo(tenantA);
        assertThat(readJson(outboxB.get(0).get("payload_json")).get("tenantId").asLong()).isEqualTo(tenantB);
    }

    @Test
    void scenario5ReadOnlyQueryServicesAndTenantDistributorIsolation() {
        String suffix = uniqueSuffix();
        long tenantA = createTenant("O5A_" + suffix, false, 7);
        long tenantB = createTenant("O5B_" + suffix, false, 7);
        TierView tierA = inTenant(tenantA, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        TierView tierB = inTenant(tenantB, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView distA1 = createDist(tenantA, "1350001" + uniqueDigits4(), null, tierA.id());
        DistributorDetailView distA2 = createDist(tenantA, "1350002" + uniqueDigits4(), null, tierA.id());
        DistributorDetailView distB1 = createDist(tenantB, "1350003" + uniqueDigits4(), null, tierB.id());

        String extA1 = "EXT-S5-A1-" + suffix;
        String extA2 = "EXT-S5-A2-" + suffix;
        String extB1 = "EXT-S5-B1-" + suffix;
        long orderA1 = createOrder(tenantA, extA1, distA1.id(), 3100L, 100L,
                List.of(new ItemInput("A1", "SKU-A1", null, "A1商品", 1, 3000L, null)));
        long orderA2 = createOrder(tenantA, extA2, distA2.id(), 4000L, 0L,
                List.of(new ItemInput("A2", "SKU-A2", null, "A2商品", 1, 4000L, null)));
        long orderB1 = createOrder(tenantB, extB1, distB1.id(), 5000L, 0L,
                List.of(new ItemInput("B1", "SKU-B1", null, "B1商品", 1, 5000L, null)));
        inTenant(tenantA, () -> orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, extA1, "REV-S5-A1-" + suffix, ReverseType.REFUND_ONLY, 500L, null)));

        // 租户端列表隔离
        var tenantAList = inTenant(tenantA, () -> tenantOrderQueryService.listOrders(
                new TenantOrderListQuery(null, null, null, null, null, null, null, 1, 20)));
        assertThat(tenantAList.total()).isEqualTo(2);
        assertThat(tenantAList.items()).extracting(s -> s.orderId())
                .containsExactlyInAnyOrder(orderA1, orderA2);
        var tenantBList = inTenant(tenantB, () -> tenantOrderQueryService.listOrders(
                new TenantOrderListQuery(null, null, null, null, null, null, null, 1, 20)));
        assertThat(tenantBList.total()).isEqualTo(1);
        assertThat(tenantBList.items().get(0).orderId()).isEqualTo(orderB1);

        // 租户端详情（含 items/snapshot/reverseOrders）与跨租户隔离
        OrderDetailView detailA1 = inTenant(tenantA, () -> tenantOrderQueryService.getOrderDetail(orderA1));
        assertThat(detailA1.order().orderId()).isEqualTo(orderA1);
        assertThat(detailA1.items()).hasSize(1);
        assertThat(detailA1.attributionSnapshot()).isNotNull();
        assertThat(detailA1.attributionSnapshot().chain()).hasSize(1);
        assertThat(detailA1.attributionSnapshot().ruleVersion()).isNull();
        assertThat(detailA1.reverseOrders()).hasSize(1);
        assertThat(detailA1.reverseOrders().get(0).status()).isEqualTo(ReverseOrderStatus.PROCESSING);

        assertBusinessError(() -> inTenant(tenantA, () -> tenantOrderQueryService.getOrderDetail(orderB1)),
                ErrorCode.NOT_FOUND);
        assertBusinessError(() -> inTenant(tenantB, () -> tenantOrderQueryService.getOrderDetail(orderA1)),
                ErrorCode.NOT_FOUND);

        // 租户端逆向列表隔离
        var reverseA = inTenant(tenantA, () -> tenantOrderQueryService.listReverseOrders(
                new TenantReverseOrderListQuery(null, null, null, null, null, null, null, 1, 20)));
        assertThat(reverseA.total()).isEqualTo(1);
        assertThat(reverseA.items().get(0).orderId()).isEqualTo(orderA1);
        var reverseB = inTenant(tenantB, () -> tenantOrderQueryService.listReverseOrders(
                new TenantReverseOrderListQuery(null, null, null, null, null, null, null, 1, 20)));
        assertThat(reverseB.total()).isZero();

        // 分销商端只返回当前分销商归因订单，拒绝他人订单，且不暴露 buyerExternalId / attributionSnapshot
        var myList = inTenant(tenantA, () -> distributorOrderQueryService.listMyOrders(
                distA1.id(), new DistributorOrderListQuery(null, null, null, 1, 20)));
        assertThat(myList.total()).isEqualTo(1);
        DistributorOrderSummaryView summary = myList.items().get(0);
        assertThat(summary.orderId()).isEqualTo(orderA1);
        assertThat(summary.distributorId()).isEqualTo(distA1.id());

        DistributorOrderDetailView myDetail = inTenant(tenantA, () ->
                distributorOrderQueryService.getMyOrderDetail(distA1.id(), orderA1));
        assertThat(myDetail.order().orderId()).isEqualTo(orderA1);
        assertThat(myDetail.items()).hasSize(1);
        assertThat(myDetail.reverseOrders()).hasSize(1);
        assertThat(DistributorOrderSummaryView.class.getRecordComponents())
                .extracting(c -> c.getName())
                .doesNotContain("buyerExternalId");
        assertThat(DistributorOrderDetailView.class.getRecordComponents())
                .extracting(c -> c.getName())
                .doesNotContain("attributionSnapshot");

        assertBusinessError(() -> inTenant(tenantA, () ->
                        distributorOrderQueryService.getMyOrderDetail(distA1.id(), orderA2)),
                ErrorCode.NOT_FOUND);
        assertBusinessError(() -> inTenant(tenantB, () ->
                        distributorOrderQueryService.getMyOrderDetail(distB1.id(), orderA1)),
                ErrorCode.NOT_FOUND);
    }

    private long createTenant(String codePrefix, boolean selfPurchaseCommission, int settlementWindowDays) {
        String adminUsername = "admin_" + codePrefix.toLowerCase();
        TenantSettingSnapshot setting = new TenantSettingSnapshot(
                0L, false, selfPurchaseCommission, settlementWindowDays, 2, 0L, 0, 0L);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                codePrefix, "订单集成测试-" + codePrefix, null, null, adminUsername, PASSWORD, null, setting),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(result.tenantId());
        tenantCodes.put(result.tenantId(), result.tenantCode());
        return result.tenantId();
    }

    private DistributorDetailView createDist(long tenantId, String mobile, Long parentId, Long tierId) {
        return inTenant(tenantId, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand(mobile, PASSWORD, "nick-" + mobile.substring(7), parentId, tierId),
                OPERATOR_ID, CLIENT_IP));
    }

    private long createOrder(long tenantId, String externalOrderNo, long distributorId,
                             long totalPaidAmount, long freightAmount, List<ItemInput> items) {
        return inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(new CreatePaidOrderCommand(
                CHANNEL, externalOrderNo, distributorId, "BUYER-" + externalOrderNo,
                false, totalPaidAmount, freightAmount, items))).orderId();
    }

    private JsonNode readJson(Object json) {
        try {
            String text = json instanceof byte[] bytes
                    ? new String(bytes, StandardCharsets.UTF_8) : String.valueOf(json);
            return objectMapper.readTree(text);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static long longVal(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof Boolean flag) {
            return flag ? 1L : 0L;
        }
        throw new IllegalStateException("Unexpected numeric value: " + value);
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        throw new IllegalStateException("Unexpected datetime value: " + value);
    }

    private static <T> T inTenant(long tenantId, Supplier<T> action) {
        return TenantContext.runInTenant(tenantId, action);
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable action,
                                            ErrorCode expected) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(expected));
    }

    private static String uniqueSuffix() {
        String raw = Long.toString(System.nanoTime(), 36).toUpperCase();
        return raw.length() > 10 ? raw.substring(raw.length() - 10) : raw;
    }

    private static String uniqueDigits4() {
        return String.format("%04d", Math.floorMod(System.nanoTime(), 10_000L));
    }
}
