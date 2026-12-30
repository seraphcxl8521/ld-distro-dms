package com.ld.dms.app.arch;

import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 演示种子 SQL 静态门禁：
 * 1）由 scripts/generate-demo-seed.mjs 生成，全部 INSERT IGNORE 幂等，不含真实敏感数据；
 * 2）覆盖 2 个租户（2 级/3 级分销）、4S 店商品目录、全状态订单/逆向/分润/结算/提现/打款样本；
 * 3）静态校验关键一致性（账户与流水按桶一致、提现在途一致、跨租户业务数据不重复）。
 */
class DemoSeedSqlTest {

    private static final Path REPO_ROOT = locateRepoRoot();
    private static final Path DEMO_SEED = REPO_ROOT.resolve(
            "dms-app/src/main/resources/db/demo/demo_seed.sql");
    private static final Pattern INSERT_IGNORE = Pattern.compile(
            "INSERT\\s+IGNORE\\s+INTO\\s+([a-zA-Z0-9_]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern RAW_INSERT = Pattern.compile(
            "\\bINSERT\\s+INTO\\s+([a-zA-Z0-9_]+)", Pattern.CASE_INSENSITIVE);
    private static final List<String> REQUIRED_TABLES = List.of(
            "tnt_tenant", "tnt_tenant_setting", "tnt_user", "tnt_role", "tnt_user_role",
            "dst_tier", "dst_distributor", "dst_reparent_log", "dst_tier_change_log",
            "cms_rule", "cms_rule_item_override", "cms_commission_record", "cms_commission_reversal",
            "ord_distribution_order", "ord_order_item", "ord_attribution_snapshot", "ord_reverse_order",
            "stl_account", "stl_ledger_entry", "stl_withdrawal_request", "stl_payout_order",
            "int_channel_config", "int_callback_log");
    private static final List<String> SENSITIVE_PATTERNS = List.of(
            "sk-", "Bearer ", "BEGIN PRIVATE KEY", "jdbc:mysql://", "password=");
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String T1_END = "2026-12-27 22:00:00";
    private static final String T2_END = "2026-12-29 22:00:00";

    private static String sql;
    private static Map<String, List<Map<String, String>>> tables;

    @BeforeAll
    static void load() throws IOException {
        sql = Files.readString(DEMO_SEED, StandardCharsets.UTF_8);
        tables = parse(sql);
    }

    @Test
    void isGeneratedAndCoversAllDemoTables() {
        assertThat(sql).contains("自动生成，请勿手工修改");
        assertThat(sql).contains("scripts/generate-demo-seed.mjs");
        for (String table : REQUIRED_TABLES) {
            assertThat(tables.get(table)).as("演示种子必须包含表 %s 的演示数据", table)
                    .isNotNull().isNotEmpty();
        }
    }

    @Test
    void allInsertsAreIdempotentInsertIgnore() {
        Matcher ignoreMatcher = INSERT_IGNORE.matcher(sql);
        int ignoreCount = 0;
        while (ignoreMatcher.find()) {
            ignoreCount++;
        }
        Matcher rawMatcher = RAW_INSERT.matcher(sql);
        int rawCount = 0;
        while (rawMatcher.find()) {
            rawCount++;
        }
        assertThat(ignoreCount).as("演示种子应使用 INSERT IGNORE 保证重复导入幂等").isGreaterThan(0);
        assertThat(rawCount).as("演示种子不应存在非幂等的裸 INSERT INTO").isZero();
    }

    @Test
    void doesNotContainRealSecretsOrProductionConnectionStrings() {
        for (String pattern : SENSITIVE_PATTERNS) {
            assertThat(sql).as("演示种子不得包含敏感内容：%s", pattern)
                    .doesNotContain(pattern);
        }
    }

    @Test
    void coversTwoTenantsWithTwoAndThreeLevelDistribution() {
        List<Map<String, String>> tenants = rows("tnt_tenant");
        assertThat(tenants).extracting(r -> r.get("tenant_code"))
                .containsExactly("DEMO_TENANT", "DEMO_TENANT_B");
        assertThat(tenants).extracting(r -> r.get("tenant_name"))
                .containsExactly("吉利领克示范4S店", "极氪领克旗舰4S店");

        Map<String, Map<String, String>> settingsByTenant = rows("tnt_tenant_setting").stream()
                .collect(Collectors.toMap(r -> r.get("tenant_id"), r -> r));
        assertThat(settingsByTenant.get("1").get("max_commission_depth")).isEqualTo("2");
        assertThat(settingsByTenant.get("2").get("max_commission_depth")).isEqualTo("3");

        Map<String, List<Map<String, String>>> distByTenant = groupBy("dst_distributor", "tenant_id");
        assertThat(distByTenant.get("1")).hasSize(20);
        assertThat(distByTenant.get("2")).hasSize(29);
        for (String tenantId : List.of("1", "2")) {
            assertThat(distByTenant.get(tenantId)).extracting(r -> r.get("status"))
                    .contains("PENDING", "ACTIVE", "REJECTED", "FROZEN", "TERMINATED");
        }
        int t1MaxDepth = distByTenant.get("1").stream().mapToInt(r -> Integer.parseInt(r.get("depth"))).max().orElse(-1);
        int t2MaxDepth = distByTenant.get("2").stream().mapToInt(r -> Integer.parseInt(r.get("depth"))).max().orElse(-1);
        assertThat(t1MaxDepth).isEqualTo(1);
        assertThat(t2MaxDepth).isEqualTo(2);

        Map<String, List<Map<String, String>>> tierByTenant = groupBy("dst_tier", "tenant_id");
        assertThat(tierByTenant.get("1")).extracting(r -> r.get("tier_code"))
                .containsExactly("T1_NORMAL", "T1_SENIOR");
        assertThat(tierByTenant.get("2")).extracting(r -> r.get("tier_code"))
                .containsExactly("T2_STAR", "T2_GOLD", "T2_PLATINUM");
    }

    @Test
    void ordersCoverAllStatusesMultiSkuAndDateSpan() {
        Map<String, List<Map<String, String>>> ordersByTenant = groupBy("ord_distribution_order", "tenant_id");
        assertThat(ordersByTenant.get("1")).hasSize(480);
        assertThat(ordersByTenant.get("2")).hasSize(560);

        Map<String, Map<String, Long>> statusCounts = new LinkedHashMap<>();
        for (String tenantId : List.of("1", "2")) {
            List<Map<String, String>> orders = ordersByTenant.get(tenantId);
            Map<String, Long> counts = orders.stream()
                    .collect(Collectors.groupingBy(r -> r.get("order_status"), Collectors.counting()));
            statusCounts.put(tenantId, counts);
            assertThat(counts.keySet()).containsExactlyInAnyOrder("PAID", "SHIPPED", "RECEIVED", "SETTLED", "CLOSED");
            List<LocalDateTime> paidTimes = orders.stream()
                    .map(r -> LocalDateTime.parse(r.get("paid_at"), TS)).toList();
            LocalDateTime min = paidTimes.stream().min(LocalDateTime::compareTo).orElseThrow();
            LocalDateTime max = paidTimes.stream().max(LocalDateTime::compareTo).orElseThrow();
            assertThat(min).isBeforeOrEqualTo(LocalDateTime.parse("2026-07-31 23:59:59", TS));
            assertThat(max).isAfterOrEqualTo(LocalDateTime.parse("2026-12-20 00:00:00", TS));
            assertThat(Duration.between(min, max).toDays()).isGreaterThanOrEqualTo(150);
        }
        assertThat(statusCounts.get("1")).containsEntry("SETTLED", 288L).containsEntry("RECEIVED", 84L)
                .containsEntry("SHIPPED", 43L).containsEntry("PAID", 51L).containsEntry("CLOSED", 14L);
        assertThat(statusCounts.get("2")).containsEntry("SETTLED", 336L).containsEntry("RECEIVED", 112L)
                .containsEntry("SHIPPED", 50L).containsEntry("PAID", 46L).containsEntry("CLOSED", 16L);

        // 多 SKU 订单
        Map<String, Long> itemsPerOrder = rows("ord_order_item").stream()
                .collect(Collectors.groupingBy(r -> r.get("order_id"), Collectors.counting()));
        long t1Multi = ordersByTenant.get("1").stream()
                .filter(o -> itemsPerOrder.getOrDefault(o.get("id"), 0L) >= 2).count();
        long t2Multi = ordersByTenant.get("2").stream()
                .filter(o -> itemsPerOrder.getOrDefault(o.get("id"), 0L) >= 2).count();
        assertThat(t1Multi).isGreaterThanOrEqualTo(100);
        assertThat(t2Multi).isGreaterThanOrEqualTo(100);

        // 订单金额与订单行自洽
        Map<String, List<Map<String, String>>> itemsByOrder = rows("ord_order_item").stream()
                .collect(Collectors.groupingBy(r -> r.get("order_id")));
        for (Map<String, String> order : rows("ord_distribution_order")) {
            long sumPaid = 0;
            long sumCommissionable = 0;
            for (Map<String, String> item : itemsByOrder.getOrDefault(order.get("id"), List.of())) {
                sumPaid += Long.parseLong(item.get("paid_amount"));
                sumCommissionable += Long.parseLong(item.get("commissionable_amount"));
            }
            assertThat(sumCommissionable).as("订单行分润基数合计")
                    .isEqualTo(Long.parseLong(order.get("commissionable_amount")));
            assertThat(Long.parseLong(order.get("total_paid_amount"))).as("订单实付=分润基数+运费")
                    .isEqualTo(sumCommissionable + Long.parseLong(order.get("freight_amount")));
            assertThat(sumPaid).isEqualTo(sumCommissionable);
        }
    }

    @Test
    void reverseOrdersAreAboutFivePercentAndCoverAllStates() {
        Map<String, List<Map<String, String>>> reversesByTenant = groupBy("ord_reverse_order", "tenant_id");
        Map<String, Integer> orderCounts = Map.of("1", 480, "2", 560);
        for (String tenantId : List.of("1", "2")) {
            List<Map<String, String>> reverses = reversesByTenant.get(tenantId);
            int expected = orderCounts.get(tenantId) * 5 / 100;
            assertThat(reverses).hasSize(expected);
            assertThat(reverses).extracting(r -> r.get("status"))
                    .contains("PROCESSING", "REFUNDED", "CLOSED");
            assertThat(reverses).extracting(r -> r.get("reverse_type"))
                    .contains("REFUND_ONLY", "RETURN_REFUND");
            assertThat(reverses).extracting(r -> r.get("has_item_detail")).contains("0", "1");
        }
    }

    @Test
    void commissionRulesAreParsableAndCoverThreeStrategiesPerTenant() {
        List<Map<String, String>> rules = rows("cms_rule");
        RuleConfigCodec codec = new RuleConfigCodec();
        for (String tenantId : List.of("1", "2")) {
            List<Map<String, String>> tenantRules = rules.stream()
                    .filter(r -> r.get("tenant_id").equals(tenantId)).toList();
            assertThat(tenantRules).as("租户 %s 分润规则不少于 3 条", tenantId).hasSizeGreaterThanOrEqualTo(3);
            assertThat(tenantRules).extracting(r -> r.get("strategy_type"))
                    .contains("MULTI_LEVEL_RATE", "TIER_DIFF", "HYBRID");
            assertThat(tenantRules.stream().filter(r -> "1".equals(r.get("is_default"))).count()).isEqualTo(1);
            for (Map<String, String> rule : tenantRules) {
                RuleConfigPayload payload = codec.parse(rule.get("rule_config_json"));
                assertThat(payload.calculationMode()).isEqualTo(CalculationMode.RATE_BPS);
                assertThat(payload.strategyType()).isEqualTo(CommissionStrategyType.valueOf(rule.get("strategy_type")));
            }
            Map<String, String> defaultRule = tenantRules.stream()
                    .filter(r -> "1".equals(r.get("is_default"))).findFirst().orElseThrow();
            RuleConfigPayload payload = codec.parse(defaultRule.get("rule_config_json"));
            assertThat(payload.strategyType()).isEqualTo(CommissionStrategyType.MULTI_LEVEL_RATE);
            if (tenantId.equals("1")) {
                assertThat(payload.levelRates()).containsEntry(1, 500).containsEntry(2, 200);
            } else {
                assertThat(payload.levelRates()).containsEntry(1, 600).containsEntry(2, 250).containsEntry(3, 120);
            }
        }
        Map<String, List<Map<String, String>>> overrides = groupBy("cms_rule_item_override", "tenant_id");
        for (String tenantId : List.of("1", "2")) {
            assertThat(overrides.get(tenantId)).isNotEmpty();
            assertThat(overrides.get(tenantId)).extracting(r -> r.get("scope_type"))
                    .contains("SKU", "CATEGORY");
            assertThat(overrides.get(tenantId)).extracting(r -> r.get("participate")).contains("0", "1");
        }
    }

    @Test
    void commissionAndSettlementSamplesCoverAllStates() {
        Map<String, List<Map<String, String>>> commissions = groupBy("cms_commission_record", "tenant_id");
        Map<String, List<Map<String, String>>> reversals = groupBy("cms_commission_reversal", "tenant_id");
        for (String tenantId : List.of("1", "2")) {
            assertThat(commissions.get(tenantId)).extracting(r -> r.get("status"))
                    .contains("PENDING", "SETTLED", "FULLY_REVERSED");
            assertThat(commissions.get(tenantId)).extracting(r -> r.get("commission_type"))
                    .contains("DIRECT", "INDIRECT");
            assertThat(reversals.get(tenantId)).extracting(r -> r.get("source_status"))
                    .contains("FROZEN", "SETTLED");
        }

        Map<String, List<Map<String, String>>> withdrawals = groupBy("stl_withdrawal_request", "tenant_id");
        Map<String, List<Map<String, String>>> payouts = groupBy("stl_payout_order", "tenant_id");
        for (String tenantId : List.of("1", "2")) {
            assertThat(withdrawals.get(tenantId)).extracting(r -> r.get("status"))
                    .contains("PENDING_REVIEW", "APPROVED", "REJECTED", "PAYING", "PAID", "PAY_FAILED", "TERMINATED");
            assertThat(withdrawals.get(tenantId)).extracting(r -> r.get("payout_channel"))
                    .contains("WECHAT", "ALIPAY", "BANK");
            assertThat(payouts.get(tenantId)).extracting(r -> r.get("status"))
                    .contains("INIT", "PAYING", "PAID", "PAY_FAILED");
            assertThat(payouts.get(tenantId)).extracting(r -> r.get("attempt_no")).contains("2");
            assertThat(payouts.get(tenantId)).extracting(r -> r.get("status"))
                    .contains("INIT", "PAYING", "PAID", "PAY_FAILED");
        }

        Map<String, List<Map<String, String>>> ledger = groupBy("stl_ledger_entry", "tenant_id");
        for (String tenantId : List.of("1", "2")) {
            assertThat(ledger.get(tenantId)).extracting(r -> r.get("biz_type")).contains(
                    "COMM_FREEZE", "COMM_SETTLE", "ARREARS_OFFSET", "REV_DEDUCT_FROZEN",
                    "REV_DEDUCT_WITHDRAWABLE", "REV_TO_ARREARS", "WITHDRAW_FREEZE", "WITHDRAW_SUCCESS",
                    "WITHDRAW_REFUND", "MANUAL_CLEARANCE");
        }
        assertThat(groupBy("int_callback_log", "tenant_id").get("1")).extracting(r -> r.get("process_status"))
                .contains("RECEIVED", "PROCESSED", "FAILED");
        assertThat(groupBy("int_callback_log", "tenant_id").get("2")).extracting(r -> r.get("process_status"))
                .contains("RECEIVED", "PROCESSED", "FAILED");
    }

    @Test
    void accountsMatchLedgerBucketsAndPendingWithdrawals() {
        Map<String, Map<String, Long>> bucketSums = new LinkedHashMap<>();
        for (Map<String, String> entry : rows("stl_ledger_entry")) {
            String key = entry.get("account_id") + ":" + entry.get("bucket");
            bucketSums.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .merge("sum", Long.parseLong(entry.get("delta_amount")), Long::sum);
        }
        Map<String, Long> inflight = rows("stl_withdrawal_request").stream()
                .filter(w -> Set.of("PENDING_REVIEW", "APPROVED", "PAYING", "PAY_FAILED")
                        .contains(w.get("status")))
                .collect(Collectors.groupingBy(w -> w.get("tenant_id") + ":" + w.get("distributor_id"),
                        Collectors.summingLong(w -> Long.parseLong(w.get("apply_amount")))));
        for (Map<String, String> account : rows("stl_account")) {
            String accountId = account.get("id");
            assertBucket(accountId, "FROZEN", account.get("frozen_amount"), bucketSums);
            assertBucket(accountId, "WITHDRAWABLE", account.get("withdrawable_amount"), bucketSums);
            assertBucket(accountId, "PENDING_WITHDRAW", account.get("pending_withdraw_amount"), bucketSums);
            assertBucket(accountId, "ARREARS", account.get("arrears_amount"), bucketSums);
            String distKey = account.get("tenant_id") + ":" + account.get("distributor_id");
            assertThat(Long.parseLong(account.get("pending_withdraw_amount")))
                    .as("在途提现合计应与账户提现中余额一致: %s", distKey)
                    .isEqualTo(inflight.getOrDefault(distKey, 0L));
        }
    }

    private static void assertBucket(String accountId, String bucket, String expected,
                                     Map<String, Map<String, Long>> bucketSums) {
        long actual = bucketSums.getOrDefault(accountId + ":" + bucket, Map.of("sum", 0L)).get("sum");
        assertThat(actual).as("账户 %s 桶 %s 流水汇总", accountId, bucket)
                .isEqualTo(Long.parseLong(expected));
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
    }

    private static void assertDisjoint(String table, String column) {
        Map<String, Set<String>> byTenant = rows(table).stream()
                .collect(Collectors.groupingBy(r -> r.get("tenant_id"),
                        Collectors.mapping(r -> r.get(column), Collectors.toCollection(LinkedHashSet::new))));
        Set<String> t1 = byTenant.getOrDefault("1", Set.of());
        Set<String> t2 = byTenant.getOrDefault("2", Set.of());
        Set<String> overlap = new LinkedHashSet<>(t1);
        overlap.retainAll(t2);
        assertThat(overlap).as("表 %s 列 %s 在两租户之间不得重复", table, column).isEmpty();
    }

    @Test
    void piiFieldsUseValidCiphertextFormatAndTimesStayInRange() {
        for (Map<String, String> dist : rows("dst_distributor")) {
            assertThat(dist.get("mobile_encrypted")).startsWith("v1:");
            assertThat(dist.get("mobile_hash")).hasSize(64).matches("[0-9a-f]{64}");
        }
        for (Map<String, String> w : rows("stl_withdrawal_request")) {
            assertThat(w.get("payee_info_encrypted")).startsWith("v1:");
        }
        for (Map<String, String> c : rows("int_channel_config")) {
            assertThat(c.get("secret_encrypted")).startsWith("v1:");
        }
        for (Map<String, String> t : rows("tnt_tenant")) {
            assertThat(t.get("contact_phone_encrypted")).startsWith("v1:");
        }
        assertWithinRange("ord_distribution_order", "paid_at");
        assertWithinRange("ord_reverse_order", "applied_at");
        assertWithinRange("stl_ledger_entry", "created_at");
        assertWithinRange("stl_withdrawal_request", "created_at");
        assertWithinRange("stl_payout_order", "created_at");
        assertWithinRange("int_callback_log", "created_at");
    }

    private static void assertWithinRange(String table, String column) {
        for (Map<String, String> row : rows(table)) {
            String end = "1".equals(row.get("tenant_id")) ? T1_END : T2_END;
            assertThat(row.get(column)).as("%s.%s 应在租户时间范围内", table, column)
                    .isLessThanOrEqualTo(end);
        }
    }

    // ------------------------------------------------------------------
    // 轻量 SQL 解析：仅解析 INSERT IGNORE 多行 VALUES
    // ------------------------------------------------------------------

    private static List<Map<String, String>> rows(String table) {
        List<Map<String, String>> result = tables.get(table);
        assertThat(result).as("表 %s 应存在于演示种子", table).isNotNull();
        return result;
    }

    private static Map<String, List<Map<String, String>>> groupBy(String table, String column) {
        return rows(table).stream().collect(Collectors.groupingBy(r -> r.get(column)));
    }

    private static Map<String, List<Map<String, String>>> parse(String sql) {
        Map<String, List<Map<String, String>>> result = new LinkedHashMap<>();
        String marker = "INSERT IGNORE INTO ";
        int pos = 0;
        while (true) {
            int idx = sql.indexOf(marker, pos);
            if (idx < 0) {
                break;
            }
            int nameStart = idx + marker.length();
            int paren = sql.indexOf('(', nameStart);
            String table = sql.substring(nameStart, paren).trim();
            int closeParen = sql.indexOf(')', paren);
            List<String> cols = Arrays.stream(sql.substring(paren + 1, closeParen).split(","))
                    .map(String::trim).toList();
            int valuesIdx = sql.indexOf("VALUES", closeParen);
            int i = valuesIdx + "VALUES".length();
            List<Map<String, String>> tableRows = result.computeIfAbsent(table, k -> new ArrayList<>());
            while (true) {
                while (i < sql.length() && Character.isWhitespace(sql.charAt(i))) {
                    i++;
                }
                if (i >= sql.length() || sql.charAt(i) != '(') {
                    break;
                }
                i++;
                Map<String, String> row = new LinkedHashMap<>();
                for (int c = 0; c < cols.size(); c++) {
                    while (Character.isWhitespace(sql.charAt(i))) {
                        i++;
                    }
                    String value;
                    if (sql.startsWith("NULL", i)) {
                        value = null;
                        i += 4;
                    } else if (sql.charAt(i) == '\'') {
                        i++;
                        StringBuilder sb = new StringBuilder();
                        while (true) {
                            char ch = sql.charAt(i++);
                            if (ch == '\\') {
                                sb.append(sql.charAt(i++));
                            } else if (ch == '\'') {
                                break;
                            } else {
                                sb.append(ch);
                            }
                        }
                        value = sb.toString();
                    } else {
                        int start = i;
                        while (i < sql.length() && sql.charAt(i) != ',' && sql.charAt(i) != ')') {
                            i++;
                        }
                        value = sql.substring(start, i).trim();
                    }
                    row.put(cols.get(c), value);
                    while (Character.isWhitespace(sql.charAt(i))) {
                        i++;
                    }
                    if (sql.charAt(i) == ',') {
                        i++;
                    } else if (sql.charAt(i) == ')') {
                        i++;
                        break;
                    }
                }
                tableRows.add(row);
                while (i < sql.length() && Character.isWhitespace(sql.charAt(i))) {
                    i++;
                }
                if (i < sql.length() && sql.charAt(i) == ',') {
                    i++;
                    continue;
                }
                if (i < sql.length() && sql.charAt(i) == ';') {
                    i++;
                    break;
                }
            }
            pos = i;
        }
        return result;
    }

    private static Path locateRepoRoot() {
        Path current = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6 && current != null; i++) {
            if (Files.exists(current.resolve("pom.xml")) && Files.exists(current.resolve("docs"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("无法定位仓库根目录");
    }
}
