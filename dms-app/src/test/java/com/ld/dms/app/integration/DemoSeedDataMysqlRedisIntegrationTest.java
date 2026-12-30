package com.ld.dms.app.integration;

import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordDetailView;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.application.tenant.DistributorPageQuery;
import com.ld.dms.distributor.application.tenant.DistributorSummaryView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.integration.application.callback.CallbackLogQuery;
import com.ld.dms.integration.application.callback.CallbackLogTransactionService;
import com.ld.dms.order.application.query.OrderDetailView;
import com.ld.dms.order.application.query.OrderSummaryView;
import com.ld.dms.order.application.query.ReverseOrderSummaryView;
import com.ld.dms.order.application.query.TenantOrderListQuery;
import com.ld.dms.order.application.query.TenantOrderQueryService;
import com.ld.dms.order.application.query.TenantReverseOrderListQuery;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.settlement.application.query.LedgerEntryView;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantAccountListQuery;
import com.ld.dms.settlement.application.query.TenantLedgerListQuery;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantSettlementQueryService;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 演示种子真实 MySQL 8.0 + Redis 集成验证：
 * 1）demo_seed.sql 可重复导入且幂等；
 * 2）两个租户（2 级/3 级分销）订单、逆向、分润、结算、提现、打款、回调、审计与覆盖规则均有数据；
 * 3）账户四桶与流水按桶汇总一致、在途提现一致、分润冲正一致、提现费用一致、跨租户业务数据不重复；
 * 4）租户 1/2 可通过真实查询服务读出演示数据与完整归因链。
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
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoSeedDataMysqlRedisIntegrationTest {

    private static final long T1 = 1L;
    private static final long T2 = 2L;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String DEMO_PII_KEY = "replace_with_base64_encoded_32_byte_key";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TenantOrderQueryService tenantOrderQueryService;

    @Autowired
    private CommissionQueryService commissionQueryService;

    @Autowired
    private TenantSettlementQueryService tenantSettlementQueryService;

    @Autowired
    private CallbackLogTransactionService callbackLogTransactionService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private PiiCryptoService piiCryptoService;

    @Value("${dms.security.pii-aes-gcm-master-key:}")
    private String configuredPiiKey;

    private JdbcTemplate jdbc;

    @BeforeAll
    void importDemoSeedTwice() throws Exception {
        jdbc = new JdbcTemplate(dataSource);
        try (Connection connection = dataSource.getConnection()) {
            EncodedResource seed = new EncodedResource(
                    new ClassPathResource("db/demo/demo_seed.sql"), StandardCharsets.UTF_8);
            ScriptUtils.executeSqlScript(connection, seed);
            ScriptUtils.executeSqlScript(connection, seed);
        }
    }

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void demoSeedIsIdempotentAndCoversBothTenants() {
        assertThat(count("SELECT COUNT(*) FROM tnt_tenant WHERE id IN (1, 2)")).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT tenant_name FROM tnt_tenant WHERE id = 1", String.class))
                .isEqualTo("吉利领克示范4S店");
        assertThat(jdbc.queryForObject("SELECT tenant_name FROM tnt_tenant WHERE id = 2", String.class))
                .isEqualTo("极氪领克旗舰4S店");
        assertThat(count("SELECT COUNT(*) FROM tnt_tenant_setting WHERE tenant_id = 1 AND max_commission_depth = 2"))
                .isEqualTo(1L);
        assertThat(count("SELECT COUNT(*) FROM tnt_tenant_setting WHERE tenant_id = 2 AND max_commission_depth = 3"))
                .isEqualTo(1L);

        assertTenantOrders(T1, 480, "2026-07-01", "2026-12-20", "2026-12-27 22:00:00");
        assertTenantOrders(T2, 560, "2026-07-06", "2026-12-20", "2026-12-29 22:00:00");

        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = 1 AND order_status = 'SETTLED'"))
                .isEqualTo(288L);
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = 1 AND order_status = 'RECEIVED'"))
                .isEqualTo(84L);
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = 1 AND order_status = 'CLOSED'"))
                .isEqualTo(14L);
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = 2 AND order_status = 'SETTLED'"))
                .isEqualTo(336L);
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = 2 AND order_status = 'RECEIVED'"))
                .isEqualTo(112L);
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = 2 AND order_status = 'CLOSED'"))
                .isEqualTo(16L);

        for (long tenantId : List.of(T1, T2)) {
            assertThat(count("SELECT COUNT(DISTINCT order_status) FROM ord_distribution_order WHERE tenant_id = ?", tenantId))
                    .as("租户 %s 订单状态全覆盖", tenantId).isEqualTo(5L);
            assertThat(count("SELECT COUNT(*) FROM ord_reverse_order WHERE tenant_id = ?", tenantId))
                    .as("租户 %s 逆向单约占订单 5%%", tenantId)
                    .isEqualTo(tenantId == T1 ? 24L : 28L);
            assertThat(count("SELECT COUNT(DISTINCT status) FROM ord_reverse_order WHERE tenant_id = ?", tenantId))
                    .isEqualTo(3L);
            assertThat(count("SELECT COUNT(DISTINCT reverse_type) FROM ord_reverse_order WHERE tenant_id = ?", tenantId))
                    .isEqualTo(2L);
            assertThat(count("SELECT COUNT(*) FROM (SELECT order_id FROM ord_order_item WHERE tenant_id = ? "
                    + "GROUP BY order_id HAVING COUNT(*) >= 2) t", tenantId))
                    .as("租户 %s 存在多 SKU 订单", tenantId).isGreaterThanOrEqualTo(100L);
            assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = ? "
                    + "AND order_status = 'RECEIVED' AND expected_settle_at <= '2026-12-30 00:00:00'", tenantId))
                    .as("RECEIVED 订单预计结算时间应晚于 2026-12-30").isZero();
            assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = ? "
                    + "AND order_status = 'CLOSED' AND refunded_amount <> commissionable_amount", tenantId)).isZero();
        }

        assertThat(count("SELECT COUNT(*) FROM dst_distributor WHERE tenant_id = 1")).isEqualTo(20L);
        assertThat(count("SELECT COUNT(*) FROM dst_distributor WHERE tenant_id = 2")).isEqualTo(29L);
        for (long tenantId : List.of(T1, T2)) {
            assertThat(count("SELECT COUNT(DISTINCT status) FROM dst_distributor WHERE tenant_id = ?", tenantId))
                    .as("租户 %s 分销商状态全覆盖", tenantId).isEqualTo(5L);
            assertThat(count("SELECT COUNT(*) FROM cms_rule WHERE tenant_id = ?", tenantId)).isEqualTo(3L);
            assertThat(count("SELECT COUNT(DISTINCT strategy_type) FROM cms_rule WHERE tenant_id = ?", tenantId))
                    .isEqualTo(3L);
            assertThat(count("SELECT COUNT(*) FROM cms_rule WHERE tenant_id = ? AND is_default = 1 AND status = 'ACTIVE'",
                    tenantId)).isEqualTo(1L);
            assertThat(count("SELECT COUNT(*) FROM cms_rule_item_override WHERE tenant_id = ?", tenantId))
                    .isGreaterThanOrEqualTo(3L);
            assertThat(count("SELECT COUNT(*) FROM dst_reparent_log WHERE tenant_id = ?", tenantId)).isGreaterThanOrEqualTo(1L);
            assertThat(count("SELECT COUNT(*) FROM dst_tier_change_log WHERE tenant_id = ?", tenantId)).isGreaterThanOrEqualTo(4L);
            assertThat(count("SELECT COUNT(DISTINCT process_status) FROM int_callback_log WHERE tenant_id = ?", tenantId))
                    .isEqualTo(3L);
        }
        assertThat(count("SELECT COUNT(*) FROM dst_distributor WHERE tenant_id = 1 AND depth > 1")).isZero();
        assertThat(count("SELECT COUNT(*) FROM dst_distributor WHERE tenant_id = 2 AND depth > 2")).isZero();
        assertThat(count("SELECT COUNT(*) FROM dst_distributor WHERE tenant_id = 2 AND depth = 2")).isPositive();
    }

    private void assertTenantOrders(long tenantId, long expectedCount, String minStart, String minEnd, String maxEnd) {
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = ?", tenantId))
                .isEqualTo(expectedCount);
        Map<String, Object> range = jdbc.queryForMap(
                "SELECT MIN(paid_at) mn, MAX(paid_at) mx FROM ord_distribution_order WHERE tenant_id = ?", tenantId);
        LocalDateTime min = toLocalDateTime(range.get("mn"));
        LocalDateTime max = toLocalDateTime(range.get("mx"));
        assertThat(min).isBeforeOrEqualTo(LocalDateTime.parse(minStart + " 23:59:59", TS));
        assertThat(max).isAfterOrEqualTo(LocalDateTime.parse(minEnd + " 00:00:00", TS));
        assertThat(java.time.Duration.between(min, max).toDays()).isGreaterThanOrEqualTo(150);
        assertThat(max).isBeforeOrEqualTo(LocalDateTime.parse(maxEnd, TS));
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = ? "
                + "AND paid_at > ?", tenantId, maxEnd)).isZero();
    }

    @Test
    void demoSeedCommissionAndSettlementInvariantsHold() {
        // 账户四桶与流水按桶汇总一致
        assertThat(count("SELECT COUNT(*) FROM stl_account a LEFT JOIN ("
                + "SELECT account_id, "
                + "SUM(CASE WHEN bucket='FROZEN' THEN delta_amount ELSE 0 END) FROZEN, "
                + "SUM(CASE WHEN bucket='WITHDRAWABLE' THEN delta_amount ELSE 0 END) WITHDRAWABLE, "
                + "SUM(CASE WHEN bucket='PENDING_WITHDRAW' THEN delta_amount ELSE 0 END) PENDING_WITHDRAW, "
                + "SUM(CASE WHEN bucket='ARREARS' THEN delta_amount ELSE 0 END) ARREARS "
                + "FROM stl_ledger_entry GROUP BY account_id) l ON l.account_id = a.id "
                + "WHERE a.frozen_amount <> COALESCE(l.FROZEN, 0) "
                + "OR a.withdrawable_amount <> COALESCE(l.WITHDRAWABLE, 0) "
                + "OR a.pending_withdraw_amount <> COALESCE(l.PENDING_WITHDRAW, 0) "
                + "OR a.arrears_amount <> COALESCE(l.ARREARS, 0)")).isZero();

        // 账户提现中余额 = 在途提现申请金额合计
        assertThat(count("SELECT COUNT(*) FROM stl_account a LEFT JOIN ("
                + "SELECT tenant_id, distributor_id, SUM(apply_amount) s FROM stl_withdrawal_request "
                + "WHERE status IN ('PENDING_REVIEW','APPROVED','PAYING','PAY_FAILED') "
                + "GROUP BY tenant_id, distributor_id) w "
                + "ON w.tenant_id = a.tenant_id AND w.distributor_id = a.distributor_id "
                + "WHERE a.pending_withdraw_amount <> COALESCE(w.s, 0)")).isZero();

        // 流水逐桶连续且 balance_after = balance_before + delta
        assertThat(count("SELECT COUNT(*) FROM ("
                + "SELECT id, account_id, bucket, delta_amount, balance_before, balance_after, "
                + "LAG(balance_after) OVER (PARTITION BY account_id, bucket ORDER BY created_at, id) prev_after, "
                + "ROW_NUMBER() OVER (PARTITION BY account_id, bucket ORDER BY created_at, id) rn "
                + "FROM stl_ledger_entry) t "
                + "WHERE balance_after <> balance_before + delta_amount "
                + "OR (rn > 1 AND balance_before <> prev_after) "
                + "OR (rn = 1 AND balance_before <> 0)")).isZero();

        // 分润冲正与明细状态一致
        assertThat(count("SELECT COUNT(*) FROM cms_commission_record r LEFT JOIN ("
                + "SELECT commission_record_id, SUM(reversal_amount) s FROM cms_commission_reversal "
                + "GROUP BY commission_record_id) v ON v.commission_record_id = r.id "
                + "WHERE r.reversed_amount <> COALESCE(v.s, 0) "
                + "OR (r.status = 'FULLY_REVERSED' AND r.reversed_amount <> r.commission_amount) "
                + "OR (r.status <> 'FULLY_REVERSED' AND r.reversed_amount >= r.commission_amount)")).isZero();
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order o WHERE o.order_status = 'CLOSED' "
                + "AND EXISTS (SELECT 1 FROM cms_commission_record r WHERE r.order_id = o.id "
                + "AND r.status <> 'FULLY_REVERSED')")).isZero();
        assertThat(count("SELECT COUNT(*) FROM cms_commission_record r "
                + "JOIN ord_distribution_order o ON o.id = r.order_id "
                + "WHERE o.order_status = 'SETTLED' AND r.status = 'PENDING'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM cms_commission_record r "
                + "JOIN ord_distribution_order o ON o.id = r.order_id "
                + "WHERE o.order_status IN ('PAID','SHIPPED','RECEIVED') AND r.status = 'SETTLED'")).isZero();

        // 提现/打款金额与状态一致、手续费与租户配置一致
        assertThat(count("SELECT COUNT(*) FROM stl_payout_order p JOIN stl_withdrawal_request w "
                + "ON w.id = p.withdrawal_id WHERE p.amount <> w.actual_amount "
                + "OR p.payout_channel <> w.payout_channel")).isZero();
        assertThat(count("SELECT COUNT(*) FROM stl_withdrawal_request w WHERE "
                + "(w.status = 'PAID' AND NOT EXISTS (SELECT 1 FROM stl_payout_order p "
                + "WHERE p.withdrawal_id = w.id AND p.status = 'PAID')) "
                + "OR (w.status = 'PAY_FAILED' AND NOT EXISTS (SELECT 1 FROM stl_payout_order p "
                + "WHERE p.withdrawal_id = w.id AND p.status = 'PAY_FAILED')) "
                + "OR (w.status = 'PAYING' AND NOT EXISTS (SELECT 1 FROM stl_payout_order p "
                + "WHERE p.withdrawal_id = w.id AND p.status IN ('INIT','PAYING'))) "
                + "OR (w.status = 'TERMINATED' AND NOT EXISTS (SELECT 1 FROM stl_payout_order p "
                + "WHERE p.withdrawal_id = w.id AND p.status = 'PAY_FAILED'))")).isZero();
        assertThat(count("SELECT COUNT(*) FROM stl_withdrawal_request w "
                + "JOIN tnt_tenant_setting s ON s.tenant_id = w.tenant_id "
                + "WHERE w.fee_amount <> ROUND(w.apply_amount * s.withdraw_fee_rate_bps / 10000) "
                + "OR w.actual_amount <> w.apply_amount - w.fee_amount "
                + "OR w.apply_amount < s.withdraw_min_amount")).isZero();
        assertThat(count("SELECT COUNT(*) FROM stl_withdrawal_request w "
                + "JOIN tnt_tenant_setting s ON s.tenant_id = w.tenant_id "
                + "WHERE s.withdraw_auto_approve_limit > 0 AND w.status = 'APPROVED' "
                + "AND w.apply_amount > s.withdraw_auto_approve_limit")).isZero();

        // 分销商物化路径、统计口径
        assertThat(count("SELECT COUNT(*) FROM dst_distributor WHERE depth <> "
                + "(LENGTH(ancestor_path) - LENGTH(REPLACE(ancestor_path, '/', '')) - 2) "
                + "OR (depth = 0 AND (parent_id <> 0 OR ancestor_path <> '/0/')) "
                + "OR (depth > 0 AND CAST(SUBSTRING_INDEX(TRIM(TRAILING '/' FROM ancestor_path), '/', -1) AS UNSIGNED) "
                + "<> parent_id)")).isZero();
        assertThat(count("SELECT COUNT(*) FROM dst_distributor d LEFT JOIN ("
                + "SELECT distributor_id, SUM(commissionable_amount) amt, COUNT(*) cnt "
                + "FROM ord_distribution_order WHERE order_status = 'SETTLED' GROUP BY distributor_id) o "
                + "ON o.distributor_id = d.id WHERE d.status <> 'TERMINATED' "
                + "AND (d.settled_sales_amount <> COALESCE(o.amt, 0) "
                + "OR d.settled_order_count <> COALESCE(o.cnt, 0))")).isZero();
        assertThat(count("SELECT COUNT(*) FROM dst_distributor d WHERE d.direct_active_count <> "
                + "(SELECT COUNT(*) FROM dst_distributor c WHERE c.parent_id = d.id AND c.status = 'ACTIVE')")).isZero();

        // 订单金额与逆向退款金额一致
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order o JOIN ("
                + "SELECT order_id, SUM(paid_amount) paid, SUM(commissionable_amount) comm, "
                + "SUM(refunded_amount) ref FROM ord_order_item GROUP BY order_id) i ON i.order_id = o.id "
                + "WHERE o.commissionable_amount <> i.comm "
                + "OR o.total_paid_amount <> o.commissionable_amount + o.freight_amount "
                + "OR o.refunded_amount <> i.ref")).isZero();
        assertThat(count("SELECT COUNT(*) FROM ord_distribution_order o WHERE o.refunded_amount <> "
                + "COALESCE((SELECT SUM(refund_amount) FROM ord_reverse_order r "
                + "WHERE r.order_id = o.id AND r.status = 'REFUNDED'), 0)")).isZero();

        // 状态与 biz_type 覆盖
        for (long tenantId : List.of(T1, T2)) {
            assertThat(columns("SELECT DISTINCT status FROM stl_withdrawal_request WHERE tenant_id = ?", tenantId))
                    .contains("PENDING_REVIEW", "APPROVED", "REJECTED", "PAYING", "PAID", "PAY_FAILED", "TERMINATED");
            assertThat(columns("SELECT DISTINCT payout_channel FROM stl_withdrawal_request WHERE tenant_id = ?", tenantId))
                    .contains("WECHAT", "ALIPAY", "BANK");
            assertThat(columns("SELECT DISTINCT status FROM stl_payout_order WHERE tenant_id = ?", tenantId))
                    .contains("INIT", "PAYING", "PAID", "PAY_FAILED");
            assertThat(columns("SELECT DISTINCT attempt_no FROM stl_payout_order WHERE tenant_id = ?", tenantId))
                    .contains("2");
            assertThat(columns("SELECT DISTINCT biz_type FROM stl_ledger_entry WHERE tenant_id = ?", tenantId))
                    .contains("COMM_FREEZE", "COMM_SETTLE", "ARREARS_OFFSET", "REV_DEDUCT_FROZEN",
                            "REV_DEDUCT_WITHDRAWABLE", "REV_TO_ARREARS", "WITHDRAW_FREEZE", "WITHDRAW_SUCCESS",
                            "WITHDRAW_REFUND", "MANUAL_CLEARANCE");
            assertThat(columns("SELECT DISTINCT status FROM cms_commission_record WHERE tenant_id = ?", tenantId))
                    .contains("PENDING", "SETTLED", "FULLY_REVERSED");
            assertThat(columns("SELECT DISTINCT source_status FROM cms_commission_reversal WHERE tenant_id = ?", tenantId))
                    .contains("FROZEN", "SETTLED");
        }

        // PII 密文格式与盲索引
        assertThat(count("SELECT COUNT(*) FROM dst_distributor WHERE mobile_encrypted NOT LIKE 'v1:%' "
                + "OR CHAR_LENGTH(mobile_hash) <> 64")).isZero();
        assertThat(count("SELECT COUNT(*) FROM stl_withdrawal_request WHERE payee_info_encrypted NOT LIKE 'v1:%'"))
                .isZero();
        assertThat(count("SELECT COUNT(*) FROM int_channel_config WHERE secret_encrypted NOT LIKE 'v1:%'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM tnt_tenant WHERE contact_phone_encrypted NOT LIKE 'v1:%'")).isZero();
        if (DEMO_PII_KEY.equals(configuredPiiKey)) {
            String encrypted = jdbc.queryForObject(
                    "SELECT mobile_encrypted FROM dst_distributor WHERE tenant_id = 1 AND id = 4001", String.class);
            assertThat(piiCryptoService.decrypt(encrypted)).startsWith("138");
            String t2Encrypted = jdbc.queryForObject(
                    "SELECT mobile_encrypted FROM dst_distributor WHERE tenant_id = 2 AND id = 4101", String.class);
            assertThat(piiCryptoService.decrypt(t2Encrypted)).startsWith("139");
        }
    }

    @Test
    void twoTenantsDoNotShareIdenticalBusinessData() {
        assertDisjoint("ord_order_item", "external_sku_id");
        assertDisjoint("ord_order_item", "sku_name");
        assertDisjoint("ord_order_item", "external_category_id");
        assertDisjoint("dst_distributor", "distributor_no");
        assertDisjoint("dst_distributor", "invite_code");
        assertDisjoint("dst_distributor", "mobile_masked");
        assertDisjoint("dst_distributor", "mobile_hash");
        assertDisjoint("ord_distribution_order", "order_no");
        assertDisjoint("ord_reverse_order", "reverse_no");
        assertDisjoint("stl_withdrawal_request", "withdraw_no");
        assertDisjoint("stl_payout_order", "payout_no");
        assertDisjoint("cms_rule", "rule_name");
        assertDisjoint("dst_tier", "tier_code");
        assertDisjoint("int_callback_log", "event_id");
        assertDisjoint("int_channel_config", "app_key");
        assertThat(columns("SELECT tenant_code FROM tnt_tenant", new Object[0]))
                .containsExactlyInAnyOrder("DEMO_TENANT", "DEMO_TENANT_B");
    }

    @Test
    void demoSeedIsQueryableThroughApplicationServices() {
        TenantContext.runInTenant(T1, () -> {
            List<OrderSummaryView> orders = tenantOrderQueryService
                    .listOrders(new TenantOrderListQuery(null, null, null, null, null, null, null,
                            null, null, null, 1, 20))
                    .items();
            assertThat(orders).hasSize(20);
            assertThat(tenantOrderQueryService.listOrders(new TenantOrderListQuery(null, null, null, null,
                    null, null, null, null, null, null, 1, 10)).total()).isEqualTo(480L);
            assertThat(orders).extracting(OrderSummaryView::orderStatus)
                    .containsAnyOf(OrderStatus.SETTLED, OrderStatus.RECEIVED, OrderStatus.PAID,
                            OrderStatus.SHIPPED, OrderStatus.CLOSED);

            long multiSkuOrderId = jdbc.queryForObject("SELECT o.id FROM ord_distribution_order o "
                    + "JOIN ord_order_item i ON i.order_id = o.id WHERE o.tenant_id = 1 "
                    + "GROUP BY o.id HAVING COUNT(i.id) >= 2 ORDER BY o.id LIMIT 1", Long.class);
            OrderDetailView detail = tenantOrderQueryService.getOrderDetail(multiSkuOrderId);
            assertThat(detail.items()).hasSizeGreaterThanOrEqualTo(2);
            assertThat(detail.attributionSnapshot().chain()).hasSizeBetween(1, 2);

            List<ReverseOrderSummaryView> reverses = tenantOrderQueryService
                    .listReverseOrders(new TenantReverseOrderListQuery(null, null, null, null, null,
                            null, null, null, null, null, 1, 30))
                    .items();
            assertThat(reverses).isNotEmpty();
            assertThat(reverses).extracting(ReverseOrderSummaryView::reverseNo)
                    .anyMatch(no -> no.startsWith("REV1-"));

            for (CommissionStatus status : List.of(CommissionStatus.PENDING, CommissionStatus.SETTLED,
                    CommissionStatus.FULLY_REVERSED)) {
                PageResult<CommissionRecordView> records = commissionQueryService.pageRecords(
                        new CommissionRecordQuery(null, null, status, null, null, null, null, 1, 10, null, null));
                assertThat(records.total()).as("分润状态 %s 应有样本", status).isPositive();
            }
            PageResult<CommissionRecordView> reversedRecords = commissionQueryService.pageRecords(
                    new CommissionRecordQuery(null, null, CommissionStatus.FULLY_REVERSED, null, null,
                            null, null, 1, 10, null, null));
            CommissionRecordDetailView reversedDetail = commissionQueryService
                    .getRecordDetail(reversedRecords.items().get(0).id());
            assertThat(reversedDetail.reversals()).isNotEmpty();
            assertThat(commissionQueryService.pageReversals(new CommissionReversalQuery(null, null, null,
                    null, null, null, null, 1, 50, null, null)).total()).isPositive();

            List<SettlementAccountView> accounts = tenantSettlementQueryService
                    .listAccounts(T1, new TenantAccountListQuery(null, null, null, 1, 50)).items();
            assertThat(accounts).hasSize(16);
            assertThat(accounts).extracting(SettlementAccountView::distributorId)
                    .contains(4001L, 4002L, 4004L);
            long accountId = accounts.stream().filter(a -> a.distributorId() == 4001L).findFirst().orElseThrow().accountId();
            List<LedgerEntryView> ledger = new ArrayList<>(tenantSettlementQueryService
                    .listLedger(T1, new TenantLedgerListQuery(4001L, null, null, null, null, null, null,
                            null, null, 1, 100)).items());
            assertThat(ledger).isNotEmpty();
            assertThat(ledger.get(0).accountId()).isEqualTo(accountId);

            PageResult<WithdrawalSummaryView> withdrawals = tenantSettlementQueryService.listWithdrawals(
                    T1, new TenantWithdrawalListQuery(null, null, null, null, null, null, null, null, null, 1, 50));
            assertThat(withdrawals.total()).isEqualTo(12L);
            assertThat(withdrawals.items()).extracting(WithdrawalSummaryView::status)
                    .contains(WithdrawalStatus.PENDING_REVIEW, WithdrawalStatus.PAID, WithdrawalStatus.PAY_FAILED);
            PageResult<PayoutOrderView> payouts = tenantSettlementQueryService.listPayouts(
                    T1, new TenantPayoutListQuery(null, null, null, null, null, null, null, null, null, null, 1, 50));
            assertThat(payouts.total()).isEqualTo(8L);
            assertThat(payouts.items()).extracting(PayoutOrderView::status)
                    .contains(PayoutOrderStatus.INIT, PayoutOrderStatus.PAYING, PayoutOrderStatus.PAID,
                            PayoutOrderStatus.PAY_FAILED);
            assertThat(callbackLogTransactionService.pageCallbacks(new CallbackLogQuery(null, null, null, null,
                    null, null, null, null, 1, 20)).total()).isEqualTo(10L);
            PageResult<DistributorSummaryView> pending = tenantDistributorService.listDistributors(
                    new DistributorPageQuery(PageQuery.of(1, 20), DistributorStatus.PENDING, null, null, null, null, null));
            assertThat(pending.total()).isEqualTo(2L);
            return null;
        });

        TenantContext.runInTenant(T2, () -> {
            assertThat(tenantOrderQueryService.listOrders(new TenantOrderListQuery(null, null, null, null,
                    null, null, null, null, null, null, 1, 10)).total()).isEqualTo(560L);
            long deepOrderId = jdbc.queryForObject("SELECT o.id FROM ord_distribution_order o "
                    + "JOIN ord_attribution_snapshot s ON s.order_id = o.id WHERE o.tenant_id = 2 "
                    + "AND JSON_LENGTH(s.chain_json) = 3 ORDER BY o.id LIMIT 1", Long.class);
            OrderDetailView deepDetail = tenantOrderQueryService.getOrderDetail(deepOrderId);
            assertThat(deepDetail.attributionSnapshot().chain()).hasSize(3);
            assertThat(deepDetail.attributionSnapshot().chain().get(0).level()).isZero();
            assertThat(deepDetail.attributionSnapshot().chain().get(2).level()).isEqualTo(2);

            assertThat(tenantSettlementQueryService.listAccounts(T2,
                    new TenantAccountListQuery(null, null, null, 1, 50)).items()).hasSize(23);
            assertThat(tenantSettlementQueryService.listWithdrawals(T2, new TenantWithdrawalListQuery(
                    null, null, null, null, null, null, null, null, null, 1, 50)).total()).isEqualTo(15L);
            assertThat(tenantSettlementQueryService.listPayouts(T2, new TenantPayoutListQuery(
                    null, null, null, null, null, null, null, null, null, null, 1, 50)).total()).isEqualTo(10L);
            assertThat(callbackLogTransactionService.pageCallbacks(new CallbackLogQuery(null, null, null, null,
                    null, null, null, null, 1, 20)).total()).isEqualTo(12L);
            return null;
        });
    }

    private void assertDisjoint(String table, String column) {
        Set<String> t1 = new HashSet<>(jdbc.queryForList(
                "SELECT " + column + " FROM " + table + " WHERE tenant_id = 1", String.class));
        Set<String> t2 = new HashSet<>(jdbc.queryForList(
                "SELECT " + column + " FROM " + table + " WHERE tenant_id = 2", String.class));
        t1.retainAll(t2);
        assertThat(t1).as("表 %s 列 %s 在两租户之间不得重复", table, column).isEmpty();
    }

    private List<String> columns(String sql, Object... args) {
        return jdbc.queryForList(sql, String.class, args).stream().filter(s -> s != null).toList();
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt;
        }
        return LocalDateTime.parse(String.valueOf(value).replace('T', ' ').substring(0, 19), TS);
    }
}
