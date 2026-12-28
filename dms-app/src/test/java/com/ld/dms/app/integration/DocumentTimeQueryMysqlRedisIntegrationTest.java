package com.ld.dms.app.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.scheduler.OutboxEventDispatcher;
import com.ld.dms.commission.application.rule.CommissionRuleCommandService;
import com.ld.dms.commission.application.rule.CreateRuleCommand;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionStrategyType;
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
import com.ld.dms.order.api.OrderCommandFacade.ApplyReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CloseReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderCompletedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderReceivedCommand;
import com.ld.dms.order.api.OrderCommandFacade.MarkOrderShippedCommand;
import com.ld.dms.order.api.OrderCommandFacade.OrderCommandResult;
import com.ld.dms.order.api.OrderCommandFacade.RefundReverseOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ReverseOrderCommandResult;
import com.ld.dms.order.domain.ReverseType;
import com.ld.dms.settlement.api.PayoutChannelOutcome;
import com.ld.dms.settlement.api.PayoutChannelPort;
import com.ld.dms.settlement.api.PayoutSubmitResult;
import com.ld.dms.settlement.application.ledger.SettlementLedgerService;
import com.ld.dms.settlement.application.payout.PayoutExecutionService;
import com.ld.dms.settlement.application.withdrawal.ApplyWithdrawalCommand;
import com.ld.dms.settlement.application.withdrawal.WithdrawalOperationResult;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 业务时间真实落库与统一查询/排序白名单（HTTP）MySQL 8.0 + Redis 集成测试（对应设计文档 013）。
 * 关闭定时调度器与 Outbox 自动派发，由测试显式驱动。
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
class DocumentTimeQueryMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "TestPass1234";
    private static final String CHANNEL = "MALL";
    private static final String ACTIVE_RULE_KEY_PREFIX = "dms:commission:active-rule:";
    private static final DateTimeFormatter HTTP_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    @MockitoBean
    private PayoutChannelPort payoutChannelPort;

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private CommissionRuleCommandService commissionRuleCommandService;

    @Autowired
    private OrderCommandFacade orderCommandFacade;

    @Autowired
    private OutboxEventDispatcher outboxEventDispatcher;

    @Autowired
    private SettlementLedgerService settlementLedgerService;

    @Autowired
    private WithdrawalRequestService withdrawalRequestService;

    @Autowired
    private PayoutExecutionService payoutExecutionService;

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

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        for (Long tenantId : createdTenantIds) {
            for (String table : List.of(
                    "cms_commission_reversal", "cms_commission_record", "cms_rule_item_override", "cms_rule",
                    "stl_payout_order", "stl_withdrawal_request", "stl_ledger_entry", "stl_account",
                    "ord_reverse_order", "ord_attribution_snapshot", "ord_order_item", "ord_distribution_order",
                    "dst_tier_change_log", "dst_reparent_log", "dst_distributor", "dst_tier",
                    "cmn_event_consume_log", "cmn_outbox_event",
                    "tnt_user_role", "tnt_user", "tnt_role", "tnt_tenant_setting")) {
                jdbcTemplate.update("DELETE FROM " + table + " WHERE tenant_id = ?", tenantId);
            }
            jdbcTemplate.update("DELETE FROM tnt_tenant WHERE id = ?", tenantId);
            redisTemplate.delete(List.of(
                    ACTIVE_RULE_KEY_PREFIX + tenantId,
                    "dms:iam:tenant:id:" + tenantId,
                    "dms:iam:tenant:code:" + tenantCodes.getOrDefault(tenantId, ""),
                    "dms:iam:tenant:setting:" + tenantId));
        }
        createdTenantIds.clear();
        tenantCodes.clear();
    }

    @Test
    void scenario1BusinessTimesPersistedAcrossOrderReverseCommissionAndSettlement() {
        String suffix = uniqueSuffix();
        TenantFixture tenant = createTenant("DT1_" + suffix);
        DistributorFixture dist = createDistributor(tenant.tenantId());
        createTenantRule(tenant.tenantId());

        LocalDateTime paidAt = LocalDateTime.of(2026, 3, 10, 9, 15, 30, 123_000_000);
        LocalDateTime shippedAt = paidAt.plusHours(1);
        LocalDateTime receivedAt = paidAt.plusHours(2);
        String extA = "EXT-DT1-A-" + suffix;
        long orderA = inTenant(tenant.tenantId(), () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extA, dist.id(), "BUYER-A", false, 10000L, 0L,
                        List.of(new ItemInput("I-A", "SKU-A", null, "商品A", 1, 10000L, 10000L)),
                        paidAt))).orderId();
        inTenant(tenant.tenantId(), () -> orderCommandFacade.markShipped(
                new MarkOrderShippedCommand(CHANNEL, extA, shippedAt)));
        inTenant(tenant.tenantId(), () -> orderCommandFacade.markReceived(
                new MarkOrderReceivedCommand(CHANNEL, extA, receivedAt)));
        inTenant(tenant.tenantId(), () -> orderCommandFacade.markCompleted(
                new MarkOrderCompletedCommand(CHANNEL, extA)));

        Map<String, Object> rowA = jdbcTemplate.queryForMap(
                "SELECT paid_at, shipped_at, received_at, expected_settle_at, settled_at "
                        + "FROM ord_distribution_order WHERE tenant_id = ? AND id = ?",
                tenant.tenantId(), orderA);
        assertThat(toLocalDateTime(rowA.get("paid_at"))).isEqualTo(paidAt);
        assertThat(toLocalDateTime(rowA.get("shipped_at"))).isEqualTo(shippedAt);
        assertThat(toLocalDateTime(rowA.get("received_at"))).isEqualTo(receivedAt);
        assertThat(toLocalDateTime(rowA.get("expected_settle_at"))).isEqualTo(receivedAt.plusDays(7));
        assertThat(rowA.get("settled_at")).isNotNull();

        // 缺省不传时间：自动回退为非空当前时间
        LocalDateTime beforeDefault = LocalDateTime.now().minusSeconds(2);
        String extB = "EXT-DT1-B-" + suffix;
        long orderB = inTenant(tenant.tenantId(), () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extB, dist.id(), "BUYER-B", false, 5000L, 0L,
                        List.of(new ItemInput("I-B", "SKU-B", null, "商品B", 1, 5000L, 5000L))))).orderId();
        inTenant(tenant.tenantId(), () -> orderCommandFacade.markShipped(new MarkOrderShippedCommand(CHANNEL, extB)));
        inTenant(tenant.tenantId(), () -> orderCommandFacade.markReceived(new MarkOrderReceivedCommand(CHANNEL, extB)));
        LocalDateTime afterDefault = LocalDateTime.now().plusSeconds(2);
        Map<String, Object> rowB = jdbcTemplate.queryForMap(
                "SELECT paid_at, shipped_at, received_at, expected_settle_at "
                        + "FROM ord_distribution_order WHERE tenant_id = ? AND id = ?",
                tenant.tenantId(), orderB);
        LocalDateTime defaultPaid = toLocalDateTime(rowB.get("paid_at"));
        LocalDateTime defaultShipped = toLocalDateTime(rowB.get("shipped_at"));
        LocalDateTime defaultReceived = toLocalDateTime(rowB.get("received_at"));
        assertThat(defaultPaid).isBetween(beforeDefault, afterDefault);
        assertThat(defaultShipped).isBetween(beforeDefault, afterDefault);
        assertThat(defaultReceived).isBetween(beforeDefault, afterDefault);
        assertThat(toLocalDateTime(rowB.get("expected_settle_at"))).isEqualTo(defaultReceived.plusDays(7));

        // 逆向申请/关闭自定义时间落库
        LocalDateTime appliedAtB = LocalDateTime.of(2026, 3, 11, 8, 0, 0, 456_000_000);
        LocalDateTime closedAtB = LocalDateTime.of(2026, 3, 11, 9, 0, 0, 789_000_000);
        String revB = "REV-DT1-B-" + suffix;
        inTenant(tenant.tenantId(), () -> orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, extB, revB, ReverseType.REFUND_ONLY, 1000L, null, appliedAtB)));
        inTenant(tenant.tenantId(), () -> orderCommandFacade.closeReverseOrder(
                new CloseReverseOrderCommand(CHANNEL, extB, revB, closedAtB)));
        Map<String, Object> reverseB = jdbcTemplate.queryForMap(
                "SELECT applied_at, closed_at FROM ord_reverse_order WHERE tenant_id = ? AND external_reverse_no = ?",
                tenant.tenantId(), revB);
        assertThat(toLocalDateTime(reverseB.get("applied_at"))).isEqualTo(appliedAtB);
        assertThat(toLocalDateTime(reverseB.get("closed_at"))).isEqualTo(closedAtB);

        // 订单 C 全额退款：自定义 appliedAt/refundedAt 落库，且分润全额冲正写 reversed_at
        LocalDateTime appliedAtC = LocalDateTime.of(2026, 3, 12, 10, 0, 0, 100_000_000);
        LocalDateTime refundedAtC = LocalDateTime.of(2026, 3, 12, 11, 30, 0, 250_000_000);
        String extC = "EXT-DT1-C-" + suffix;
        String revC = "REV-DT1-C-" + suffix;
        long orderC = inTenant(tenant.tenantId(), () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extC, dist.id(), "BUYER-C", false, 10000L, 0L,
                        List.of(new ItemInput("I-C", "SKU-C", null, "商品C", 1, 10000L, 10000L))))).orderId();
        inTenant(tenant.tenantId(), () -> orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, extC, revC, ReverseType.REFUND_ONLY, 10000L, null, appliedAtC)));
        inTenant(tenant.tenantId(), () -> orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, extC, revC, ReverseType.REFUND_ONLY, 10000L, null, refundedAtC)));
        Map<String, Object> reverseC = jdbcTemplate.queryForMap(
                "SELECT applied_at, refunded_at FROM ord_reverse_order WHERE tenant_id = ? AND external_reverse_no = ?",
                tenant.tenantId(), revC);
        assertThat(toLocalDateTime(reverseC.get("applied_at"))).isEqualTo(appliedAtC);
        assertThat(toLocalDateTime(reverseC.get("refunded_at"))).isEqualTo(refundedAtC);
        assertThat(toLocalDateTime(jdbcTemplate.queryForObject(
                "SELECT closed_at FROM ord_distribution_order WHERE tenant_id = ? AND id = ?",
                Object.class, tenant.tenantId(), orderC))).isEqualTo(refundedAtC);

        // 两轮派发：Created -> 分润明细；Refunded -> 全额冲正 reversed_at；Calculated/Settled -> 账本
        outboxEventDispatcher.dispatchOnce();
        outboxEventDispatcher.dispatchOnce();
        Map<String, Object> recordC = jdbcTemplate.queryForMap(
                "SELECT status, reversed_amount, reversed_at FROM cms_commission_record "
                        + "WHERE tenant_id = ? AND order_id = ?",
                tenant.tenantId(), orderC);
        assertThat(recordC.get("status")).isEqualTo("FULLY_REVERSED");
        assertThat(longVal(recordC.get("reversed_amount"))).isEqualTo(1000L);
        assertThat(toLocalDateTime(recordC.get("reversed_at"))).isEqualTo(refundedAtC);

        // 结算：打款成功写提现 paid_at，失败写打款 failed_at，人工终止写提现 terminated_at
        seedBalance(tenant.tenantId(), dist.id(), 10000L);
        when(payoutChannelPort.submitPayout(any()))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.SUCCESS, "BANK-TRADE-0001", null, null))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.FAILED, null, "BANK_REJECT", "银行退回"));

        long paidWithdrawalId = applyAndApprove(tenant.tenantId(), dist.id(), 1000L);
        payoutExecutionService.executeApprovedPayout(tenant.tenantId(), paidWithdrawalId);
        Map<String, Object> paidWithdrawal = jdbcTemplate.queryForMap(
                "SELECT status, paid_at FROM stl_withdrawal_request WHERE tenant_id = ? AND id = ?",
                tenant.tenantId(), paidWithdrawalId);
        assertThat(paidWithdrawal.get("status")).isEqualTo("PAID");
        assertThat(paidWithdrawal.get("paid_at")).isNotNull();
        Map<String, Object> paidPayout = jdbcTemplate.queryForMap(
                "SELECT status, paid_at FROM stl_payout_order WHERE tenant_id = ? AND withdrawal_id = ?",
                tenant.tenantId(), paidWithdrawalId);
        assertThat(paidPayout.get("status")).isEqualTo("PAID");
        assertThat(paidPayout.get("paid_at")).isNotNull();

        long failedWithdrawalId = applyAndApprove(tenant.tenantId(), dist.id(), 1000L);
        payoutExecutionService.executeApprovedPayout(tenant.tenantId(), failedWithdrawalId);
        Map<String, Object> failedPayout = jdbcTemplate.queryForMap(
                "SELECT status, failed_at FROM stl_payout_order WHERE tenant_id = ? AND withdrawal_id = ?",
                tenant.tenantId(), failedWithdrawalId);
        assertThat(failedPayout.get("status")).isEqualTo("PAY_FAILED");
        assertThat(failedPayout.get("failed_at")).isNotNull();

        inTenant(tenant.tenantId(), () -> withdrawalRequestService.terminateFailedWithdrawal(
                tenant.tenantId(), failedWithdrawalId, OPERATOR_ID, "渠道退回"));
        Map<String, Object> terminated = jdbcTemplate.queryForMap(
                "SELECT status, terminated_at FROM stl_withdrawal_request WHERE tenant_id = ? AND id = ?",
                tenant.tenantId(), failedWithdrawalId);
        assertThat(terminated.get("status")).isEqualTo("TERMINATED");
        assertThat(terminated.get("terminated_at")).isNotNull();
    }

    @Test
    void scenario2UnifiedTimeQueryFilterSortAndInvalidParamsReturn400() throws Exception {
        String suffix = uniqueSuffix();
        TenantFixture tenant = createTenant("DT2_" + suffix);
        DistributorFixture dist = createDistributor(tenant.tenantId());
        createTenantRule(tenant.tenantId());
        String token = tenantLogin(tenant.tenantCode(), tenant.adminUsername());

        String extO1 = "EXT-DT2-O1-" + suffix;
        String extO2 = "EXT-DT2-O2-" + suffix;
        LocalDateTime paidAtO1 = LocalDateTime.of(2026, 5, 1, 10, 0, 0);
        LocalDateTime paidAtO2 = LocalDateTime.of(2026, 5, 1, 12, 0, 0);
        long orderO1 = inTenant(tenant.tenantId(), () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extO1, dist.id(), "BUYER-O1", false, 5000L, 0L,
                        List.of(new ItemInput("I-1", "SKU-1", null, "商品1", 1, 5000L, 5000L)), paidAtO1))).orderId();
        long orderO2 = inTenant(tenant.tenantId(), () -> orderCommandFacade.createPaidOrder(
                new CreatePaidOrderCommand(CHANNEL, extO2, dist.id(), "BUYER-O2", false, 10000L, 0L,
                        List.of(new ItemInput("I-2", "SKU-2", null, "商品2", 1, 10000L, 10000L)), paidAtO2))).orderId();
        inTenant(tenant.tenantId(), () -> orderCommandFacade.markCompleted(
                new MarkOrderCompletedCommand(CHANNEL, extO1)));

        LocalDateTime appliedAtO2 = LocalDateTime.of(2026, 5, 2, 8, 0, 0);
        LocalDateTime refundedAtO2 = LocalDateTime.of(2026, 5, 3, 10, 0, 0);
        String revO2 = "REV-DT2-O2-" + suffix;
        inTenant(tenant.tenantId(), () -> orderCommandFacade.applyReverseOrder(new ApplyReverseOrderCommand(
                CHANNEL, extO2, revO2, ReverseType.REFUND_ONLY, 10000L, null, appliedAtO2)));
        inTenant(tenant.tenantId(), () -> orderCommandFacade.refundReverseOrder(new RefundReverseOrderCommand(
                CHANNEL, extO2, revO2, ReverseType.REFUND_ONLY, 10000L, null, refundedAtO2)));
        outboxEventDispatcher.dispatchOnce();
        outboxEventDispatcher.dispatchOnce();

        seedBalance(tenant.tenantId(), dist.id(), 10000L);
        when(payoutChannelPort.submitPayout(any()))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.SUCCESS, "BANK-TRADE-0002", null, null))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.FAILED, null, "BANK_REJECT", "银行退回"));
        long paidWithdrawalId = applyAndApprove(tenant.tenantId(), dist.id(), 1000L);
        payoutExecutionService.executeApprovedPayout(tenant.tenantId(), paidWithdrawalId);
        long failedWithdrawalId = applyAndApprove(tenant.tenantId(), dist.id(), 1000L);
        payoutExecutionService.executeApprovedPayout(tenant.tenantId(), failedWithdrawalId);

        // 订单 paidAt 左闭右开 [from, to)：10:00 包含，12:00 排除
        JsonNode ordersByPaid = getData(token,
                "/api/tenant/v1/orders?timeField=paidAt&from=2026-05-01T10:00:00&to=2026-05-01T12:00:00"
                        + "&sortBy=paidAt&sortDir=ASC");
        assertThat(ordersByPaid.path("total").asLong()).isEqualTo(1);
        assertThat(ordersByPaid.path("items").get(0).path("externalOrderNo").asText()).isEqualTo(extO1);

        // 订单按 paidAt DESC 排序
        JsonNode ordersDesc = getData(token, "/api/tenant/v1/orders?sortBy=paidAt&sortDir=DESC");
        assertThat(ordersDesc.path("items").get(0).path("externalOrderNo").asText()).isEqualTo(extO2);
        assertThat(ordersDesc.path("items").get(1).path("externalOrderNo").asText()).isEqualTo(extO1);

        // 订单按 settledAt 过滤
        JsonNode ordersBySettled = getData(token, "/api/tenant/v1/orders?timeField=settledAt&from="
                + recentRangeFrom() + "&to=" + recentRangeTo() + "&sortBy=settledAt&sortDir=DESC");
        assertThat(ordersBySettled.path("total").asLong()).isEqualTo(1);
        assertThat(ordersBySettled.path("items").get(0).path("externalOrderNo").asText()).isEqualTo(extO1);

        // 订单行按主单 paidAt 过滤与排序
        JsonNode itemsByPaid = getData(token,
                "/api/tenant/v1/orders/items?timeField=paidAt&from=2026-05-01T11:00:00&to=2026-05-01T13:00:00"
                        + "&sortBy=paidAt&sortDir=DESC");
        assertThat(itemsByPaid.path("total").asLong()).isEqualTo(1);
        assertThat(itemsByPaid.path("items").get(0).path("externalOrderNo").asText()).isEqualTo(extO2);
        assertThat(itemsByPaid.path("items").get(0).path("externalItemId").asText()).isEqualTo("I-2");

        // 逆向单按 appliedAt 过滤与排序
        JsonNode reverses = getData(token,
                "/api/tenant/v1/reverse-orders?timeField=appliedAt&from=2026-05-02T07:00:00&to=2026-05-02T09:00:00"
                        + "&sortBy=appliedAt&sortDir=DESC");
        assertThat(reverses.path("total").asLong()).isEqualTo(1);
        assertThat(reverses.path("items").get(0).path("externalReverseNo").asText()).isEqualTo(revO2);
        assertThat(reverses.path("items").get(0).path("appliedAt").asText()).startsWith("2026-05-02T08:00:00");

        // 分润明细按 reversedAt 过滤与排序
        JsonNode commissions = getData(token,
                "/api/tenant/v1/commission/records?timeField=reversedAt&from=2026-05-03T09:00:00"
                        + "&to=2026-05-03T11:00:00&sortBy=reversedAt&sortDir=DESC");
        assertThat(commissions.path("total").asLong()).isEqualTo(1);
        assertThat(commissions.path("items").get(0).path("orderId").asLong()).isEqualTo(orderO2);
        assertThat(commissions.path("items").get(0).path("status").asText()).isEqualTo("FULLY_REVERSED");

        // 提现按 paidAt 过滤
        JsonNode withdrawals = getData(token, "/api/tenant/v1/settlement/withdrawals?timeField=paidAt&from="
                + recentRangeFrom() + "&to=" + recentRangeTo() + "&sortBy=paidAt&sortDir=DESC");
        assertThat(withdrawals.path("total").asLong()).isEqualTo(1);
        assertThat(withdrawals.path("items").get(0).path("id").asLong()).isEqualTo(paidWithdrawalId);
        assertThat(withdrawals.path("items").get(0).path("paidAt").asText()).isNotBlank();

        // 打款执行单按 failedAt 过滤
        JsonNode payouts = getData(token, "/api/tenant/v1/settlement/payouts?timeField=failedAt&from="
                + recentRangeFrom() + "&to=" + recentRangeTo() + "&sortBy=failedAt&sortDir=DESC");
        assertThat(payouts.path("total").asLong()).isEqualTo(1);
        assertThat(payouts.path("items").get(0).path("withdrawalId").asLong()).isEqualTo(failedWithdrawalId);
        assertThat(payouts.path("items").get(0).path("status").asText()).isEqualTo("PAY_FAILED");
        assertThat(payouts.path("items").get(0).path("failedAt").asText()).isNotBlank();

        // 非法 timeField / sortBy / sortDir / from>=to 返回 400
        assertBadRequest(token, "/api/tenant/v1/orders?timeField=bogus");
        assertBadRequest(token, "/api/tenant/v1/orders?sortBy=bogus");
        assertBadRequest(token, "/api/tenant/v1/orders?sortDir=up");
        assertBadRequest(token, "/api/tenant/v1/orders?from=2026-05-02T00:00:00&to=2026-05-02T00:00:00");
        assertBadRequest(token, "/api/tenant/v1/orders?from=2026-05-03T00:00:00&to=2026-05-02T00:00:00");
    }

    private TenantFixture createTenant(String codePrefix) {
        String suffix = uniqueSuffix();
        String code = codePrefix + "_" + suffix;
        String adminUsername = "adm_" + suffix.toLowerCase();
        TenantSettingSnapshot setting = new TenantSettingSnapshot(
                0L, false, false, 7, 2, 0L, 0, 0L);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                code, "单据时间查询集成测试-" + code, null, null, adminUsername, PASSWORD, null, setting),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(result.tenantId());
        tenantCodes.put(result.tenantId(), result.tenantCode());
        return new TenantFixture(result.tenantId(), result.tenantCode(), result.adminUsername());
    }

    private DistributorFixture createDistributor(long tenantId) {
        TierView tier = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        String mobile = "138" + String.format("%08d", Math.floorMod(System.nanoTime(), 100_000_000L));
        DistributorDetailView view = inTenant(tenantId, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand(mobile, PASSWORD, "nick", null, tier.id()), OPERATOR_ID, CLIENT_IP));
        return new DistributorFixture(view.id());
    }

    private void createTenantRule(long tenantId) {
        RuleConfigPayload config = new RuleConfigPayload(CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS, Map.of(1, 1000), Map.of(), Map.of(), Map.of());
        inTenant(tenantId, () -> commissionRuleCommandService.createRule(
                new CreateRuleCommand("10%规则", CommissionStrategyType.MULTI_LEVEL_RATE, config,
                        RuleStatus.ACTIVE, true)));
    }

    private void seedBalance(long tenantId, long distributorId, long amount) {
        String key = "SEED-" + uniqueSuffix();
        inTenant(tenantId, () -> {
            settlementLedgerService.freezeCommission(tenantId, distributorId, key + "-FREEZE", key, amount);
            settlementLedgerService.settleCommission(tenantId, distributorId, key + "-SETTLE", key, amount);
            return null;
        });
    }

    private long applyAndApprove(long tenantId, long distributorId, long amount) {
        WithdrawalOperationResult applied = withdrawalRequestService.applyWithdrawal(new ApplyWithdrawalCommand(
                tenantId, distributorId, amount, PayoutChannel.BANK,
                new PayeeInfo(null, null, "招商银行", "6225880012345678", null, "王五")));
        assertThat(applied.status().name()).isEqualTo("PENDING_REVIEW");
        inTenant(tenantId, () -> withdrawalRequestService.approveWithdrawal(
                tenantId, applied.withdrawalId(), OPERATOR_ID));
        return applied.withdrawalId();
    }

    private String tenantLogin(String tenantCode, String username) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = json(Map.of("tenantCode", tenantCode, "username", username, "password", PASSWORD));
        ResponseEntity<String> resp = restTemplate.exchange("/api/tenant/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode root = readJson(resp.getBody());
        assertThat(root.path("code").asInt()).isZero();
        return root.path("data").path("token").asText();
    }

    private JsonNode getData(String token, String path) {
        ResponseEntity<String> resp = get(token, path);
        assertThat(resp.getStatusCode()).as(path + " -> " + resp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode root = readJson(resp.getBody());
        assertThat(root.path("code").asInt()).as(resp.getBody()).isZero();
        return root.path("data");
    }

    private void assertBadRequest(String token, String path) {
        ResponseEntity<String> resp = get(token, path);
        assertThat(resp.getStatusCode()).as(path + " -> " + resp.getBody()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(readJson(resp.getBody()).path("code").asInt()).isEqualTo(40000);
    }

    private ResponseEntity<String> get(String token, String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(null, headers), String.class);
    }

    private static String recentRangeFrom() {
        return LocalDateTime.now().minusMinutes(5).format(HTTP_TIME);
    }

    private static String recentRangeTo() {
        return LocalDateTime.now().plusMinutes(5).format(HTTP_TIME);
    }

    private JsonNode readJson(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid JSON body", e);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON serialization failed", e);
        }
    }

    private static long longVal(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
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

    private static <T> T inTenant(long tenantId, java.util.function.Supplier<T> action) {
        return TenantContext.runInTenant(tenantId, action);
    }

    private static String uniqueSuffix() {
        String raw = Long.toString(System.nanoTime(), 36).toUpperCase();
        return raw.length() > 10 ? raw.substring(raw.length() - 10) : raw;
    }

    private record TenantFixture(long tenantId, String tenantCode, String adminUsername) {
    }

    private record DistributorFixture(long id) {
    }
}
