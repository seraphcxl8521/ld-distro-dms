package com.ld.dms.app.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.scheduler.OutboxEventDispatcher;
import com.ld.dms.commission.application.event.ActiveRuleProvider;
import com.ld.dms.commission.application.event.ActiveRuleSnapshot;
import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.DistributorCommissionSummaryView;
import com.ld.dms.commission.application.rule.CommissionRuleCommandService;
import com.ld.dms.commission.application.rule.CommissionRuleDetailView;
import com.ld.dms.commission.application.rule.CreateOverrideCommand;
import com.ld.dms.commission.application.rule.CreateRuleCommand;
import com.ld.dms.commission.application.rule.UpdateRuleCommand;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.order.api.OrderCommandFacade;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderCommandFacade.RefundReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ReverseOrderCommandResult;
import com.ld.dms.order.api.OrderOutboxEvents;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.settlement.application.withdrawal.ApplyWithdrawalCommand;
import com.ld.dms.settlement.application.withdrawal.WithdrawalRequestService;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 分润规则缓存 + Outbox 异步闭环真实 MySQL 8.0 + Redis 端到端集成测试（对应设计文档 012 验收场景）。
 * 关闭定时派发器，由测试显式调用 {@link OutboxEventDispatcher#dispatchOnce()} 精准驱动每一步投递。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dms.order.settlement-scan-delay-ms=3600000",
                "dms.order.settlement-scan-initial-delay-ms=3600000",
                "dms.settlement.payout-query-delay-ms=3600000",
                "dms.settlement.payout-query-initial-delay-ms=3600000",
                "dms.outbox.dispatcher.enabled=false"
        })
class CommissionOutboxMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "Passw0rd2026";
    private static final String CHANNEL = "MALL";
    private static final String ACTIVE_RULE_KEY_PREFIX = "dms:commission:active-rule:";

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private OrderCommandFacade orderCommandFacade;

    @Autowired
    private CommissionRuleCommandService commissionRuleCommandService;

    @Autowired
    private CommissionQueryService commissionQueryService;

    @Autowired
    private ActiveRuleProvider activeRuleProvider;

    @Autowired
    private OutboxEventDispatcher outboxEventDispatcher;

    @Autowired
    private WithdrawalRequestService withdrawalRequestService;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private final List<Long> createdTenantIds = new ArrayList<>();
    private final Map<Long, String> tenantCodes = new HashMap<>();
    private final Map<Long, String> tenantAdminUsernames = new HashMap<>();
    private final Map<Long, String> distributorMobiles = new HashMap<>();

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        for (Long tenantId : createdTenantIds) {
            jdbcTemplate.update("DELETE FROM int_callback_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM int_channel_config WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cms_commission_reversal WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cms_commission_record WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cms_rule_item_override WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cms_rule WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_payout_order WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_withdrawal_request WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_ledger_entry WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_account WHERE tenant_id = ?", tenantId);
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
                    ACTIVE_RULE_KEY_PREFIX + tenantId,
                    "dms:iam:tenant:id:" + tenantId,
                    "dms:iam:tenant:code:" + tenantCodes.getOrDefault(tenantId, ""),
                    "dms:iam:tenant:setting:" + tenantId));
        }
        createdTenantIds.clear();
        tenantCodes.clear();
        tenantAdminUsernames.clear();
        distributorMobiles.clear();
    }

    @Test
    void scenario1ForwardCommissionSettlementUnfreezeAndAutoUpgradeFullCycle() throws Exception {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("C1_" + suffix, 3);
        TierView t1 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        TierView t2 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T2", "二级", 2,
                        "{\"matchMode\":\"ALL\",\"minSettledSalesAmount\":8000}")));
        DistributorDetailView a = createDist(tenantId, "1380001" + uniqueDigits4(), null, t1.id());
        DistributorDetailView b = createDist(tenantId, "1380002" + uniqueDigits4(), a.id(), t1.id());
        DistributorDetailView c = createDist(tenantId, "1380003" + uniqueDigits4(), b.id(), t1.id());

        // 配置 HYBRID 生效默认规则：多级 1 级 500bps、2 级 200bps；极差 tierLevel 1=300bps、2=500bps
        RuleConfigPayload mainConfig = new RuleConfigPayload(CommissionStrategyType.HYBRID,
                CalculationMode.RATE_BPS, Map.of(1, 500, 2, 200), Map.of(1, 300, 2, 500), Map.of(), Map.of());
        CommissionRuleDetailView created = inTenant(tenantId, () -> commissionRuleCommandService.createRule(
                new CreateRuleCommand("默认HYBRID", CommissionStrategyType.HYBRID, mainConfig,
                        RuleStatus.ACTIVE, true)));
        long ruleId = created.rule().id();
        assertThat(created.rule().version()).isEqualTo(1);
        // 写事务 afterCommit 已淘汰缓存；首次读取回源并回填 Redis
        assertThat(redisTemplate.hasKey(ACTIVE_RULE_KEY_PREFIX + tenantId)).isFalse();
        ActiveRuleSnapshot snapshot = inTenant(tenantId, () ->
                activeRuleProvider.getActiveDefaultRule(tenantId)).orElseThrow();
        assertThat(snapshot.ruleId()).isEqualTo(ruleId);
        String cachedJson = redisTemplate.opsForValue().get(ACTIVE_RULE_KEY_PREFIX + tenantId);
        assertThat(cachedJson).isNotBlank().contains("\"1\":500").contains("\"2\":200");

        // SKU 覆盖：SKU-OVERRIDE 参与且固定金额 600 分/件；SKU-NO 不参与分润
        inTenant(tenantId, () -> commissionRuleCommandService.createOverride(ruleId,
                new CreateOverrideCommand(OverrideScopeType.SKU, "SKU-OVERRIDE", true,
                        new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE,
                                CalculationMode.FIXED_AMOUNT, Map.of(), Map.of(),
                                Map.of(1, 600L), Map.of()))));
        inTenant(tenantId, () -> commissionRuleCommandService.createOverride(ruleId,
                new CreateOverrideCommand(OverrideScopeType.SKU, "SKU-NO", false, null)));
        assertThat(redisTemplate.hasKey(ACTIVE_RULE_KEY_PREFIX + tenantId)).isFalse();

        // 订单：行1 commissionable=10000（归因链 c(tier1)->b(tier1)->a(tier1)，深度 3 截断到 maxDepth=3）
        // 行2 SKU-OVERRIDE 数量 2 -> 固定 1200；行3 SKU-NO 不参与
        // 行1 计算（归因链 c -> b -> a，tierLevel 均为 1）：
        //   MULTI_LEVEL: depth1 500bps=500 -> c；depth2 200bps=200 -> b
        //   TIER_DIFF: chain tierLevel 均为 1，首个节点 c 取 tierDiffRates[1]=300bps=300，后续同档不再产生
        //   行1 合计 c=800, b=200
        // 行2 SKU-OVERRIDE 固定金额：depth1 600*2=1200 -> c（MULTI_LEVEL_RATE 固定模式无 tierDiff）
        // 行3 不参与
        String ext = "EXT-C1-" + suffix;
        OrderCommandResult orderResult = inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, ext, c.id(), "BUYER-C1", false, 8000L, 0L,
                        List.of(
                                new ItemInput("I-1", "SKU-1", "CAT-1", "普通商品", 1, 5000L, 5000L),
                                new ItemInput("I-2", "SKU-OVERRIDE", null, "覆盖商品", 2, 2400L, 2400L),
                                new ItemInput("I-3", "SKU-NO", null, "不参与商品", 1, 600L, 600L)))));
        long orderId = orderResult.orderId();

        // 首次 dispatchOnce：消费 DistributionOrderCreated -> 落 cms_commission_record(PENDING) + 写 CommissionCalculated
        int firstDispatch = outboxEventDispatcher.dispatchOnce();
        assertThat(firstDispatch).isGreaterThanOrEqualTo(1);
        List<Map<String, Object>> records = jdbcTemplate.queryForList(
                "SELECT * FROM cms_commission_record WHERE tenant_id = ? AND order_id = ? ORDER BY id ASC",
                tenantId, orderId);
        assertThat(records).isNotEmpty();
        assertThat(records).allSatisfy(r -> assertThat(r.get("status")).isEqualTo("PENDING"));
        long totalCommission = records.stream().mapToLong(r -> longVal(r.get("commission_amount"))).sum();
        assertThat(totalCommission).isPositive();
        // 校验 SKU-NO 不参与：没有任何 order_item 对应其 orderItemId；SKU-OVERRIDE 固定金额 1200
        Long overrideItemId = jdbcTemplate.queryForObject(
                "SELECT id FROM ord_order_item WHERE tenant_id = ? AND order_id = ? AND external_sku_id = ?",
                Long.class, tenantId, orderId, "SKU-OVERRIDE");
        Long noItemId = jdbcTemplate.queryForObject(
                "SELECT id FROM ord_order_item WHERE tenant_id = ? AND order_id = ? AND external_sku_id = ?",
                Long.class, tenantId, orderId, "SKU-NO");
        assertThat(records).noneMatch(r -> longVal(r.get("order_item_id")) == noItemId);
        Map<String, Object> overrideRecord = records.stream()
                .filter(r -> longVal(r.get("order_item_id")) == overrideItemId).findFirst().orElseThrow();
        assertThat(longVal(overrideRecord.get("commission_amount"))).isEqualTo(1200L);
        assertThat(longVal(overrideRecord.get("beneficiary_distributor_id"))).isEqualTo(c.id());
        assertThat(overrideRecord.get("commission_type")).isEqualTo("DIRECT");

        // 第二次 dispatchOnce：消费 CommissionCalculated -> 冻结入账
        outboxEventDispatcher.dispatchOnce();
        Map<Long, Long> expectedByDist = new HashMap<>();
        for (Map<String, Object> r : records) {
            expectedByDist.merge(longVal(r.get("beneficiary_distributor_id")),
                    longVal(r.get("commission_amount")), Long::sum);
        }
        for (Map.Entry<Long, Long> e : expectedByDist.entrySet()) {
            assertThat(accountFrozen(tenantId, e.getKey())).isEqualTo(e.getValue());
            assertThat(accountWithdrawable(tenantId, e.getKey())).isZero();
        }
        // 四桶守恒校验（分销商 c）
        assertFourBucketConservation(tenantId, c.id());

        // 分销商端 /records 与 /summary 查询口径
        String distToken = loginDistributor(tenantCodes.get(tenantId), distributorMobiles.get(c.id()));
        ResponseEntity<String> myRecords = httpGet(
                "/api/distributor/v1/commission/records?orderId=" + orderId, distToken, Map.of());
        assertThat(myRecords.getStatusCode()).as(myRecords.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode recordsData = readJson(myRecords.getBody()).path("data");
        assertThat(recordsData.path("total").asLong()).isGreaterThanOrEqualTo(1);
        for (JsonNode item : recordsData.path("items")) {
            assertThat(item.path("beneficiaryDistributorId").asLong()).isEqualTo(c.id());
            assertThat(item.path("status").asText()).isEqualTo("PENDING");
        }
        ResponseEntity<String> mySummary = httpGet("/api/distributor/v1/commission/summary", distToken, Map.of());
        assertThat(mySummary.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode summaryData = readJson(mySummary.getBody()).path("data");
        assertThat(summaryData.path("pendingAmount").asLong()).isEqualTo(expectedByDist.get(c.id()));

        // 推进订单至完结结算 -> 写 DistributionOrderSettled -> dispatchOnce：dms-commission 置 SETTLED + 写 CommissionSettled，dms-distributor 触发自动晋升
        inTenant(tenantId, () -> orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, ext)));
        outboxEventDispatcher.dispatchOnce();
        List<Map<String, Object>> settledRecords = jdbcTemplate.queryForList(
                "SELECT * FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?", tenantId, orderId);
        assertThat(settledRecords).allSatisfy(r -> {
            assertThat(r.get("status")).isEqualTo("SETTLED");
            assertThat(r.get("settled_at")).isNotNull();
        });
        // 直接分销商 c 的结算业绩累加（commissionable_amount 合计 = 行1 5000 + 行2 2400 + 行3 600 = 8000）
        Map<String, Object> distC = jdbcTemplate.queryForMap(
                "SELECT tier_id, tier_level, settled_sales_amount, settled_order_count FROM dst_distributor WHERE id = ?",
                c.id());
        assertThat(longVal(distC.get("settled_sales_amount"))).isEqualTo(8000L);
        assertThat(((Number) distC.get("tier_level")).intValue()).isEqualTo(2);
        assertThat(((Number) distC.get("tier_id")).longValue()).isEqualTo(t2.id());

        // 再驱动 dispatchOnce：消费 CommissionSettled -> 冻结转可提现
        outboxEventDispatcher.dispatchOnce();
        for (Map.Entry<Long, Long> e : expectedByDist.entrySet()) {
            assertThat(accountFrozen(tenantId, e.getKey())).isZero();
            assertThat(accountWithdrawable(tenantId, e.getKey())).isEqualTo(e.getValue());
            assertFourBucketConservation(tenantId, e.getKey());
        }

        // 更新规则后 afterCommit 淘汰缓存并递增 version
        inTenant(tenantId, () -> {
            activeRuleProvider.getActiveDefaultRule(tenantId);
            return null;
        });
        assertThat(redisTemplate.hasKey(ACTIVE_RULE_KEY_PREFIX + tenantId)).isTrue();
        RuleConfigPayload updatedConfig = new RuleConfigPayload(CommissionStrategyType.HYBRID,
                CalculationMode.RATE_BPS, Map.of(1, 400, 2, 100), Map.of(1, 300, 2, 500), Map.of(), Map.of());
        CommissionRuleDetailView updated = inTenant(tenantId, () ->
                commissionRuleCommandService.updateRule(ruleId,
                        new UpdateRuleCommand("默认HYBRID-v2", CommissionStrategyType.HYBRID, updatedConfig)));
        assertThat(updated.rule().version()).isEqualTo(2);
        assertThat(redisTemplate.hasKey(ACTIVE_RULE_KEY_PREFIX + tenantId)).isFalse();
    }

    @Test
    void scenario2FrozenPartialRefundAndSettledFullRefundArrears() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("C2_" + suffix, 3);
        TierView t1 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView dist = createDist(tenantId, "1381001" + uniqueDigits4(), null, t1.id());

        // 单级 1000bps 规则
        RuleConfigPayload config = new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS, Map.of(1, 1000), Map.of(), Map.of(), Map.of());
        inTenant(tenantId, () -> commissionRuleCommandService.createRule(
                new CreateRuleCommand("10%规则", CommissionStrategyType.MULTI_LEVEL_RATE, config,
                        RuleStatus.ACTIVE, true)));

        // 订单 A：10000 分，commission=1000；PENDING 态部分退款 4000
        String extA = "EXT-C2-A-" + suffix;
        long orderA = inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extA, dist.id(), "BUYER-A", false, 10000L, 0L,
                        List.of(new ItemInput("I-A", "SKU-A", null, "A商品", 1, 10000L, 10000L))))).orderId();
        outboxEventDispatcher.dispatchOnce(); // Created -> record + Calculated
        outboxEventDispatcher.dispatchOnce(); // Calculated -> frozen 1000
        assertThat(accountFrozen(tenantId, dist.id())).isEqualTo(1000L);

        // 部分退款 4000（比例 40% -> 冲正 400）
        ReverseOrderCommandResult reverseA = inTenant(tenantId, () -> orderCommandFacade.refundReverseOrder(
                new RefundReverseOrderCommand(CHANNEL, extA, "REV-C2-A-" + suffix,
                        ReverseType.REFUND_ONLY, 4000L, null)));
        assertThat(reverseA.status().name()).isEqualTo("REFUNDED");
        outboxEventDispatcher.dispatchOnce(); // ReverseOrderRefunded -> reversal + CommissionReversed
        Map<String, Object> recordA = jdbcTemplate.queryForMap(
                "SELECT * FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?", tenantId, orderA);
        assertThat(longVal(recordA.get("reversed_amount"))).isEqualTo(400L);
        assertThat(recordA.get("status")).isEqualTo("PENDING");
        assertThat(recordA.get("reversed_at")).isNull();
        Map<String, Object> reversalA = jdbcTemplate.queryForMap(
                "SELECT * FROM cms_commission_reversal WHERE tenant_id = ? AND order_id = ?", tenantId, orderA);
        assertThat(reversalA.get("source_status")).isEqualTo("FROZEN");
        assertThat(longVal(reversalA.get("reversal_amount"))).isEqualTo(400L);
        outboxEventDispatcher.dispatchOnce(); // CommissionReversed -> reverseFrozen 400
        assertThat(accountFrozen(tenantId, dist.id())).isEqualTo(600L);
        assertFourBucketConservation(tenantId, dist.id());

        // 订单 A 结算：净额 600 转可提现
        inTenant(tenantId, () -> orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, extA)));
        outboxEventDispatcher.dispatchOnce(); // Settled -> SETTLED + CommissionSettled
        outboxEventDispatcher.dispatchOnce(); // CommissionSettled -> settle 600
        assertThat(accountFrozen(tenantId, dist.id())).isZero();
        assertThat(accountWithdrawable(tenantId, dist.id())).isEqualTo(600L);
        assertFourBucketConservation(tenantId, dist.id());

        // 订单 B：10000 分，commission=1000；全额结算 -> withdrawable=1600；之后全额退款 10000，可提现仅 1600 -> 扣完 1600 转欠款 400
        String extB = "EXT-C2-B-" + suffix;
        long orderB = inTenant(tenantId, () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extB, dist.id(), "BUYER-B", false, 10000L, 0L,
                        List.of(new ItemInput("I-B", "SKU-B", null, "B商品", 1, 10000L, 10000L))))).orderId();
        outboxEventDispatcher.dispatchOnce(); // Created
        outboxEventDispatcher.dispatchOnce(); // Calculated -> frozen 1000
        inTenant(tenantId, () -> orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, extB)));
        outboxEventDispatcher.dispatchOnce(); // Settled -> SETTLED
        outboxEventDispatcher.dispatchOnce(); // CommissionSettled -> withdrawable +1000
        assertThat(accountWithdrawable(tenantId, dist.id())).isEqualTo(1600L);
        assertThat(accountFrozen(tenantId, dist.id())).isZero();

        // 提现 1200 进入在途（pending_withdraw），剩余可提现 400
        withdrawalRequestService.applyWithdrawal(new ApplyWithdrawalCommand(
                tenantId, dist.id(), 1200L, PayoutChannel.WECHAT,
                new PayeeInfo("openid-" + suffix, null, null, null, "张三", null)));
        assertThat(accountWithdrawable(tenantId, dist.id())).isEqualTo(400L);

        ReverseOrderCommandResult reverseB = inTenant(tenantId, () -> orderCommandFacade.refundReverseOrder(
                new RefundReverseOrderCommand(CHANNEL, extB, "REV-C2-B-" + suffix,
                        ReverseType.REFUND_ONLY, 10000L, null)));
        assertThat(reverseB.status().name()).isEqualTo("REFUNDED");
        outboxEventDispatcher.dispatchOnce(); // ReverseOrderRefunded -> reversal + CommissionReversed
        Map<String, Object> recordB = jdbcTemplate.queryForMap(
                "SELECT * FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?", tenantId, orderB);
        assertThat(recordB.get("status")).isEqualTo("FULLY_REVERSED");
        assertThat(longVal(recordB.get("reversed_amount"))).isEqualTo(1000L);
        assertThat(recordB.get("reversed_at")).isNotNull();
        Map<String, Object> reversalB = jdbcTemplate.queryForMap(
                "SELECT * FROM cms_commission_reversal WHERE tenant_id = ? AND order_id = ?", tenantId, orderB);
        assertThat(reversalB.get("source_status")).isEqualTo("SETTLED");
        assertThat(longVal(reversalB.get("reversal_amount"))).isEqualTo(1000L);
        outboxEventDispatcher.dispatchOnce(); // CommissionReversed -> reverseSettled 1000
        assertThat(accountWithdrawable(tenantId, dist.id())).isZero();
        assertThat(accountArrears(tenantId, dist.id())).isEqualTo(600L);
        assertThat(accountFrozen(tenantId, dist.id())).isZero();
        assertFourBucketConservation(tenantId, dist.id());
    }

    @Test
    void scenario3OutOfOrderSelfHealingAndZeroCommissionTenant() {
        String suffix = uniqueSuffix();
        // 租户 Z：未配置规则，落单后消费 Created 视为 0 分润正常完成，后续结算不阻塞
        long tenantZ = createTenant("C3Z_" + suffix, 3);
        TierView tz = inTenant(tenantZ, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView dz = createDist(tenantZ, "1382001" + uniqueDigits4(), null, tz.id());
        String extZ = "EXT-C3-Z-" + suffix;
        long orderZ = inTenant(tenantZ, () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extZ, dz.id(), "BUYER-Z", false, 5000L, 0L,
                        List.of(new ItemInput("I-Z", "SKU-Z", null, "Z商品", 1, 5000L, 5000L))))).orderId();
        outboxEventDispatcher.dispatchOnce(); // Created consumed as 0-commission
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_id = ? AND event_type = ?",
                String.class, tenantZ, orderZ, OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED)).isEqualTo("SENT");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?",
                Integer.class, tenantZ, orderZ)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_event_consume_log WHERE tenant_id = ? AND consumer_group = ? AND event_key = ?",
                Integer.class, tenantZ, "CMS_ORDER_CREATED", "ORDER_CREATED:" + orderZ)).isEqualTo(1);
        // 无规则订单结算时，Settled 正常写入消费日志，不抛乱序异常
        inTenant(tenantZ, () -> orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, extZ)));
        outboxEventDispatcher.dispatchOnce();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM cmn_outbox_event WHERE tenant_id = ? AND aggregate_id = ? AND event_type = ?",
                String.class, tenantZ, orderZ, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED)).isEqualTo("SENT");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_event_consume_log WHERE tenant_id = ? AND consumer_group = ? AND event_key = ?",
                Integer.class, tenantZ, "CMS_ORDER_SETTLED", "ORDER_SETTLED:" + orderZ)).isEqualTo(1);

        // 租户 O：构造乱序（Settled 先于 Created 投递）
        long tenantO = createTenant("C3O_" + suffix, 3);
        TierView to = inTenant(tenantO, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView d1 = createDist(tenantO, "1382002" + uniqueDigits4(), null, to.id());
        DistributorDetailView d2 = createDist(tenantO, "1382003" + uniqueDigits4(), null, to.id());
        RuleConfigPayload config = new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS, Map.of(1, 1000), Map.of(), Map.of(), Map.of());
        inTenant(tenantO, () -> commissionRuleCommandService.createRule(
                new CreateRuleCommand("10%规则", CommissionStrategyType.MULTI_LEVEL_RATE, config,
                        RuleStatus.ACTIVE, true)));
        String extO = "EXT-C3-O-" + suffix;
        long orderO = inTenant(tenantO, () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extO, d1.id(), "BUYER-O", false, 5000L, 0L,
                        List.of(new ItemInput("I-O", "SKU-O", null, "O商品", 1, 5000L, 5000L))))).orderId();
        // 先完成订单结算产生 DistributionOrderSettled，但延迟 Created（把 Created 的 next_retry_at 推后）
        inTenant(tenantO, () -> orderCommandFacade.markCompleted(new MarkOrderCompletedCommand(CHANNEL, extO)));
        jdbcTemplate.update(
                "UPDATE cmn_outbox_event SET next_retry_at = ? WHERE tenant_id = ? AND event_type = ? AND aggregate_id = ?",
                LocalDateTime.now().plusHours(1), tenantO, OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED, orderO);
        // 驱动 dispatcher：Settled 先被消费，因 Created 未消费而抛错重试（retry_count=1，next_retry_at 退避，不写消费日志）
        outboxEventDispatcher.dispatchOnce();
        Map<String, Object> settledEvent = jdbcTemplate.queryForMap(
                "SELECT * FROM cmn_outbox_event WHERE tenant_id = ? AND event_type = ? AND aggregate_id = ?",
                tenantO, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED, orderO);
        assertThat(settledEvent.get("status")).isEqualTo("NEW");
        assertThat(((Number) settledEvent.get("retry_count")).intValue()).isEqualTo(1);
        assertThat(settledEvent.get("next_retry_at")).isNotNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_event_consume_log WHERE tenant_id = ? AND consumer_group = ? AND event_key = ?",
                Integer.class, tenantO, "CMS_ORDER_SETTLED", "ORDER_SETTLED:" + orderO)).isZero();

        // 恢复 Created 到期并重放：先消费 Created，再让 Settled 到期重放成功收敛
        jdbcTemplate.update(
                "UPDATE cmn_outbox_event SET next_retry_at = NULL WHERE tenant_id = ? AND event_type = ? AND aggregate_id = ?",
                tenantO, OrderOutboxEvents.DISTRIBUTION_ORDER_CREATED, orderO);
        outboxEventDispatcher.dispatchOnce(); // Created -> records + CommissionCalculated; Settled retry still next_retry_at future
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?",
                Integer.class, tenantO, orderO)).isEqualTo(1);
        // 让 Settled 立即到期后再消费
        jdbcTemplate.update(
                "UPDATE cmn_outbox_event SET next_retry_at = NULL WHERE tenant_id = ? AND event_type = ? AND aggregate_id = ?",
                tenantO, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED, orderO);
        outboxEventDispatcher.dispatchOnce();
        Map<String, Object> settledAfter = jdbcTemplate.queryForMap(
                "SELECT * FROM cmn_outbox_event WHERE tenant_id = ? AND event_type = ? AND aggregate_id = ?",
                tenantO, OrderOutboxEvents.DISTRIBUTION_ORDER_SETTLED, orderO);
        assertThat(settledAfter.get("status")).isEqualTo("SENT");
        assertThat(((Number) settledAfter.get("retry_count")).intValue()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?",
                String.class, tenantO, orderO)).isEqualTo("SETTLED");
        // 再驱动一次：CommissionCalculated / CommissionSettled 入账
        outboxEventDispatcher.dispatchOnce();
        outboxEventDispatcher.dispatchOnce();
        assertThat(accountFrozen(tenantO, d1.id())).isZero();
        assertThat(accountWithdrawable(tenantO, d1.id())).isEqualTo(500L);
        assertFourBucketConservation(tenantO, d1.id());
        assertThat(accountWithdrawable(tenantO, d2.id())).isZero();
    }

    @Test
    void scenario4MultiTenantIsolation() throws Exception {
        String suffix = uniqueSuffix();
        long tenantA = createTenant("C4A_" + suffix, 3);
        long tenantB = createTenant("C4B_" + suffix, 3);
        TierView tA = inTenant(tenantA, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        TierView tB = inTenant(tenantB, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        DistributorDetailView dA = createDist(tenantA, "1383001" + uniqueDigits4(), null, tA.id());
        DistributorDetailView dB = createDist(tenantB, "1383002" + uniqueDigits4(), null, tB.id());

        RuleConfigPayload cfgA = new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS, Map.of(1, 500), Map.of(), Map.of(), Map.of());
        RuleConfigPayload cfgB = new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS, Map.of(1, 2000), Map.of(), Map.of(), Map.of());
        long ruleA = inTenant(tenantA, () -> commissionRuleCommandService.createRule(
                new CreateRuleCommand("A规则", CommissionStrategyType.MULTI_LEVEL_RATE, cfgA,
                        RuleStatus.ACTIVE, true))).rule().id();
        inTenant(tenantB, () -> commissionRuleCommandService.createRule(
                new CreateRuleCommand("B规则", CommissionStrategyType.MULTI_LEVEL_RATE, cfgB,
                        RuleStatus.ACTIVE, true)));

        String extA = "EXT-C4-A-" + suffix;
        String extB = "EXT-C4-B-" + suffix;
        long orderA = inTenant(tenantA, () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extA, dA.id(), "BUYER-C4A", false, 10000L, 0L,
                        List.of(new ItemInput("I-A", "SKU-A", null, "A商品", 1, 10000L, 10000L))))).orderId();
        long orderB = inTenant(tenantB, () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extB, dB.id(), "BUYER-C4B", false, 10000L, 0L,
                        List.of(new ItemInput("I-B", "SKU-B", null, "B商品", 1, 10000L, 10000L))))).orderId();
        outboxEventDispatcher.dispatchOnce(); // Created both
        outboxEventDispatcher.dispatchOnce(); // Calculated both

        // 租户 A 规则/明细/账户状态与租户 B 完全隔离
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cms_rule WHERE tenant_id = ?", Integer.class, tenantA)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cms_rule WHERE tenant_id = ?", Integer.class, tenantB)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT commission_amount FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?",
                Long.class, tenantA, orderA)).isEqualTo(500L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT commission_amount FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?",
                Long.class, tenantB, orderB)).isEqualTo(2000L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?",
                Integer.class, tenantA, orderB)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cms_commission_record WHERE tenant_id = ? AND order_id = ?",
                Integer.class, tenantB, orderA)).isZero();

        // 应用层查询跨租户隔离
        assertThat(inTenant(tenantA, () -> commissionQueryService.pageRecords(
                new CommissionRecordQuery(orderB, null, null, null, null, null, null, 1, 20, null, null))).total()).isZero();
        assertThat(inTenant(tenantA, () -> commissionQueryService.getDistributorSummary(dB.id()))
                .pendingAmount()).isZero();

        // HTTP 租户端隔离：A 看不到 B 的明细
        String tokenA = loginTenant(tenantCodes.get(tenantA), tenantAdminUsernames.get(tenantA));
        String tokenB = loginTenant(tenantCodes.get(tenantB), tenantAdminUsernames.get(tenantB));
        ResponseEntity<String> respA = httpGet(
                "/api/tenant/v1/commission/records?orderId=" + orderB, tokenA,
                Map.of("X-Tenant-Id", String.valueOf(tenantB)));
        assertThat(respA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readJson(respA.getBody()).path("data").path("total").asLong()).isZero();
        ResponseEntity<String> ownB = httpGet(
                "/api/tenant/v1/commission/records?orderId=" + orderB, tokenB, Map.of());
        assertThat(ownB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readJson(ownB.getBody()).path("data").path("total").asLong()).isEqualTo(1);
        // 租户 A 查 B 的规则详情 -> 404
        ResponseEntity<String> crossRule = httpGet(
                "/api/tenant/v1/commission/rules/" + ruleA, tokenB, Map.of());
        assertThat(crossRule.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private long createTenant(String codePrefix, int maxCommissionDepth) {
        String adminUsername = "admin_" + codePrefix.toLowerCase();
        TenantSettingSnapshot setting = new TenantSettingSnapshot(
                0L, false, false, 7, maxCommissionDepth, 0L, 0, 0L);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                codePrefix, "分润集成测试-" + codePrefix, null, null, adminUsername, PASSWORD, null, setting),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(result.tenantId());
        tenantCodes.put(result.tenantId(), result.tenantCode());
        tenantAdminUsernames.put(result.tenantId(), result.adminUsername());
        return result.tenantId();
    }

    private DistributorDetailView createDist(long tenantId, String mobile, Long parentId, Long tierId) {
        DistributorDetailView view = inTenant(tenantId, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand(mobile, PASSWORD, "nick-" + mobile.substring(7), parentId, tierId),
                OPERATOR_ID, CLIENT_IP));
        distributorMobiles.put(view.id(), mobile);
        return view;
    }

    private long accountFrozen(long tenantId, long distributorId) {
        return accountColumn(tenantId, distributorId, "frozen_amount");
    }

    private long accountWithdrawable(long tenantId, long distributorId) {
        return accountColumn(tenantId, distributorId, "withdrawable_amount");
    }

    private long accountArrears(long tenantId, long distributorId) {
        return accountColumn(tenantId, distributorId, "arrears_amount");
    }

    private long accountColumn(long tenantId, long distributorId, String column) {
        List<Long> values = jdbcTemplate.queryForList(
                "SELECT " + column + " FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                Long.class, tenantId, distributorId);
        return values.isEmpty() ? 0L : values.get(0);
    }

    private void assertFourBucketConservation(long tenantId, long distributorId) {
        Map<String, Long> bucketSums = new HashMap<>();
        jdbcTemplate.queryForList(
                        "SELECT bucket, SUM(delta_amount) AS total FROM stl_ledger_entry "
                                + "WHERE tenant_id = ? AND distributor_id = ? GROUP BY bucket",
                        tenantId, distributorId)
                .forEach(row -> bucketSums.put(String.valueOf(row.get("bucket")),
                        ((Number) row.get("total")).longValue()));
        Map<String, Object> accountRow = jdbcTemplate.queryForMap(
                "SELECT frozen_amount, withdrawable_amount, pending_withdraw_amount, arrears_amount "
                        + "FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                tenantId, distributorId);
        assertThat(bucketSums.getOrDefault("FROZEN", 0L)).isEqualTo(longVal(accountRow.get("frozen_amount")));
        assertThat(bucketSums.getOrDefault("WITHDRAWABLE", 0L))
                .isEqualTo(longVal(accountRow.get("withdrawable_amount")));
        assertThat(bucketSums.getOrDefault("PENDING_WITHDRAW", 0L))
                .isEqualTo(longVal(accountRow.get("pending_withdraw_amount")));
        assertThat(bucketSums.getOrDefault("ARREARS", 0L)).isEqualTo(longVal(accountRow.get("arrears_amount")));
    }

    private String loginTenant(String tenantCode, String username) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", tenantCode, "username", username, "password", PASSWORD));
        ResponseEntity<String> resp = httpPost("/api/tenant/v1/auth/login", null, body, Map.of());
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode root = readJson(resp.getBody());
        assertThat(root.path("code").asInt()).isZero();
        return root.path("data").path("token").asText();
    }

    private String loginDistributor(String tenantCode, String mobile) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", tenantCode, "mobile", mobile, "password", PASSWORD));
        ResponseEntity<String> resp = httpPost("/api/distributor/v1/auth/login", null, body, Map.of());
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode root = readJson(resp.getBody());
        assertThat(root.path("code").asInt()).isZero();
        return root.path("data").path("token").asText();
    }

    private ResponseEntity<String> httpPost(String path, String token, String body, Map<String, String> extraHeaders) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        extraHeaders.forEach(headers::set);
        return restTemplate.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> httpGet(String path, String token, Map<String, String> extraHeaders) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        extraHeaders.forEach(headers::set);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(null, headers), String.class);
    }

    private JsonNode readJson(Object json) {
        try {
            String text = json instanceof byte[] bytes
                    ? new String(bytes, java.nio.charset.StandardCharsets.UTF_8) : String.valueOf(json);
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

    private static <T> T inTenant(long tenantId, Supplier<T> action) {
        return TenantContext.runInTenant(tenantId, action);
    }

    private static String uniqueSuffix() {
        String raw = Long.toString(System.nanoTime(), 36).toUpperCase();
        return raw.length() > 10 ? raw.substring(raw.length() - 10) : raw;
    }

    private static String uniqueDigits4() {
        return String.format("%04d", Math.floorMod(System.nanoTime(), 10_000L));
    }
}
