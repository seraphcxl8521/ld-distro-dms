package com.ld.dms.app.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.application.tenant.CreateTenantUserCommand;
import com.ld.dms.tenant.application.tenant.TenantUserService;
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

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 受控 CSV 导出真实 MySQL + Redis 集成测试：权限与跨租户/跨分销商隔离、时间窗与行数预检、真实 Redis 限流、
 * UTF-8 BOM、RFC-4180 转义、防公式注入、金额/百分比格式与提现 PII 脱敏。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dms.order.settlement-scan-delay-ms=3600000",
                "dms.order.settlement-scan-initial-delay-ms=3600000",
                "dms.settlement.payout-query-delay-ms=3600000",
                "dms.settlement.payout-query-initial-delay-ms=3600000",
                "dms.outbox.dispatcher.enabled=false",
                "dms.export.max-rows.tenant=2",
                "dms.export.max-rows.distributor=2"
        })
class DocumentExportSecurityMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "InitPass1";
    private static final AtomicLong ID_SEQ = new AtomicLong(System.currentTimeMillis() * 1000L);
    private static final DateTimeFormatter QUERY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private TenantUserService tenantUserService;

    @Autowired
    private PiiCryptoService piiCryptoService;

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
            jdbcTemplate.update("DELETE FROM ord_order_item WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM ord_distribution_order WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cms_commission_record WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cms_commission_reversal WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_payout_order WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_withdrawal_request WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_ledger_entry WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM stl_account WHERE tenant_id = ?", tenantId);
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
            clearRateLimits(tenantId);
        }
        createdTenantIds.clear();
        tenantCodes.clear();
    }

    @Test
    void permissionsIsolationWindowLimitAndRateLimit() {
        String suffix = uniqueSuffix();
        TenantFixture tenantA = createTenant("EXA_" + suffix);
        TenantFixture tenantB = createTenant("EXB_" + suffix);
        TierView tierA = createTier(tenantA.tenantId());
        TierView tierB = createTier(tenantB.tenantId());
        String distA1Mobile = nextMobile();
        DistributorDetailView distA1 = createDist(tenantA.tenantId(), distA1Mobile, tierA.id());
        DistributorDetailView distA2 = createDist(tenantA.tenantId(), nextMobile(), tierA.id());
        DistributorDetailView distB1 = createDist(tenantB.tenantId(), nextMobile(), tierB.id());

        LocalDateTime rowTime = LocalDateTime.now().minusHours(1).withNano(0);
        LocalDateTime from = LocalDateTime.now().minusDays(1).withNano(0);
        LocalDateTime to = LocalDateTime.now().plusDays(1).withNano(0);
        String window = "from=" + QUERY_TIME.format(from) + "&to=" + QUERY_TIME.format(to);

        seedOrder(tenantA.tenantId(), "ORD-A1-" + suffix, distA1.id(), 1000L, rowTime);
        seedOrder(tenantA.tenantId(), "ORD-A2-" + suffix, distA2.id(), 2000L, rowTime);
        seedOrder(tenantB.tenantId(), "ORD-B1-" + suffix, distB1.id(), 3000L, rowTime);

        // 1. 缺少 export:execute 权限的租户运营账号 -> 403
        String operatorUsername = "oper_" + suffix.toLowerCase();
        createTenantUser(tenantA.tenantId(), operatorUsername, "OPERATOR");
        String operatorToken = loginTenant(tenantA.tenantCode(), operatorUsername);
        ResponseEntity<String> noPerm = httpGetString("/api/tenant/v1/orders/export?" + window, operatorToken);
        assertThat(noPerm.getStatusCode()).as(noPerm.getBody()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(readJson(noPerm.getBody()).path("code").asInt()).isEqualTo(40300);

        // 2. 租户 A 导出不含租户 B 数据（即使伪造 X-Tenant-Id）
        String adminAToken = loginTenant(tenantA.tenantCode(), tenantA.adminUsername());
        clearRateLimits(tenantA.tenantId());
        ResponseEntity<byte[]> tenantAExport = httpGetBytes(
                "/api/tenant/v1/orders/export?" + window, adminAToken, Map.of("X-Tenant-Id", String.valueOf(tenantB.tenantId())));
        assertThat(tenantAExport.getStatusCode()).as(csvBody(tenantAExport)).isEqualTo(HttpStatus.OK);
        String tenantACsv = csvBody(tenantAExport);
        assertThat(tenantACsv).contains("ORD-A1-" + suffix, "ORD-A2-" + suffix);
        assertThat(tenantACsv).doesNotContain("ORD-B1-" + suffix);

        // 3. 分销商 A1 导出仅含本人数据，不含同租户分销商 A2 与租户 B
        String distA1Token = loginDistributor(tenantA.tenantCode(), distA1Mobile);
        clearRateLimits(tenantA.tenantId());
        ResponseEntity<byte[]> distExport = httpGetBytes(
                "/api/distributor/v1/orders/export?" + window, distA1Token, Map.of());
        assertThat(distExport.getStatusCode()).as(csvBody(distExport)).isEqualTo(HttpStatus.OK);
        String distCsv = csvBody(distExport);
        assertThat(distCsv).contains("ORD-A1-" + suffix);
        assertThat(distCsv).doesNotContain("ORD-A2-" + suffix, "ORD-B1-" + suffix);

        // 4. 分销商访问租户导出接口 -> 403
        ResponseEntity<String> crossChannel = httpGetString(
                "/api/tenant/v1/orders/export?" + window, distA1Token);
        assertThat(crossChannel.getStatusCode()).as(crossChannel.getBody()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(readJson(crossChannel.getBody()).path("code").asInt()).isEqualTo(40300);

        // 5. 已登录分销商被冻结后继续访问 -> 40305
        jdbcTemplate.update("UPDATE dst_distributor SET status = 'FROZEN' WHERE tenant_id = ? AND id = ?",
                tenantA.tenantId(), distA1.id());
        ResponseEntity<String> frozen = httpGetString(
                "/api/distributor/v1/orders/export?" + window, distA1Token);
        assertThat(frozen.getStatusCode()).as(frozen.getBody()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(readJson(frozen.getBody()).path("code").asInt()).isEqualTo(40305);

        // 6. 时间窗校验：缺 from/to 与跨度超过 93 天均返回 400
        ResponseEntity<String> missingWindow = httpGetString("/api/tenant/v1/orders/export", adminAToken);
        assertThat(missingWindow.getStatusCode()).as(missingWindow.getBody()).isEqualTo(HttpStatus.BAD_REQUEST);
        ResponseEntity<String> tooLong = httpGetString(
                "/api/tenant/v1/orders/export?from=2026-01-01T00:00:00&to=2026-06-01T00:00:00", adminAToken);
        assertThat(tooLong.getStatusCode()).as(tooLong.getBody()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 7. 超过租户单次行数上限 2 -> 422(42219) 且返回 JSON，无残缺 CSV
        seedOrder(tenantA.tenantId(), "ORD-A3-" + suffix, distA2.id(), 4000L, rowTime);
        clearRateLimits(tenantA.tenantId());
        ResponseEntity<byte[]> overLimit = httpGetBytes(
                "/api/tenant/v1/orders/export?" + window, adminAToken, Map.of());
        assertThat(overLimit.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        MediaType limitContentType = overLimit.getHeaders().getContentType();
        assertThat(limitContentType).isNotNull();
        assertThat(limitContentType.isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        byte[] limitBody = overLimit.getBody() == null ? new byte[0] : overLimit.getBody();
        assertThat(hasUtf8Bom(limitBody)).isFalse();
        String limitJson = new String(limitBody, StandardCharsets.UTF_8);
        assertThat(readJson(limitJson).path("code").asInt()).isEqualTo(42219);
        assertThat(limitJson).doesNotContain("订单ID");

        // 8. 真实 Redis 限流：同一操作员连续两次导出，第 1 次 200，第 2 次 429 + Retry-After
        String adminBToken = loginTenant(tenantB.tenantCode(), tenantB.adminUsername());
        clearRateLimits(tenantB.tenantId());
        ResponseEntity<byte[]> first = httpGetBytes(
                "/api/tenant/v1/orders/export?" + window, adminBToken, Map.of());
        assertThat(first.getStatusCode()).as(csvBody(first)).isEqualTo(HttpStatus.OK);
        ResponseEntity<String> second = httpGetString(
                "/api/tenant/v1/orders/export?" + window, adminBToken);
        assertThat(second.getStatusCode()).as(second.getBody()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(readJson(second.getBody()).path("code").asInt()).isEqualTo(42900);
        String retryAfter = second.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        assertThat(retryAfter).isNotBlank();
        assertThat(Long.parseLong(retryAfter)).isGreaterThanOrEqualTo(1L);
    }

    @Test
    void csvFormatMaskingEscapingAndFormulaInjection() {
        String suffix = uniqueSuffix();
        TenantFixture tenant = createTenant("EXC_" + suffix);
        TierView tier = createTier(tenant.tenantId());
        DistributorDetailView dist = createDist(tenant.tenantId(), nextMobile(), tier.id());
        long tenantId = tenant.tenantId();
        long distId = dist.id();

        LocalDateTime rowTime = LocalDateTime.now().minusHours(1).withNano(0);
        LocalDateTime from = LocalDateTime.now().minusDays(1).withNano(0);
        LocalDateTime to = LocalDateTime.now().plusDays(1).withNano(0);
        String window = "from=" + QUERY_TIME.format(from) + "&to=" + QUERY_TIME.format(to);

        long orderId = seedOrder(tenantId, "ORD-FMT-" + suffix, distId, 12345L, rowTime);
        String rawSkuName = "=CMD(),\"quoted\"\nline2";
        seedOrderItem(tenantId, orderId, rawSkuName, rowTime);
        seedCommissionRecord(tenantId, orderId, distId, rowTime);
        seedLedgerEntry(tenantId, distId, rowTime);
        String plaintextCard = "6222021234567890123";
        String plaintextMobile = "13912345678";
        String encryptedPayee = piiCryptoService.encrypt(
                "{\"cardNo\":\"" + plaintextCard + "\",\"mobile\":\"" + plaintextMobile + "\"}");
        String maskedPayee = "138****1234 (张*)";
        seedWithdrawal(tenantId, distId, encryptedPayee, maskedPayee, "+1+1", rowTime);

        String adminToken = loginTenant(tenant.tenantCode(), tenant.adminUsername());

        // 订单导出：UTF-8 BOM、附件头、金额为元且保留 2 位小数
        clearRateLimits(tenantId);
        ResponseEntity<byte[]> orderResp = httpGetBytes("/api/tenant/v1/orders/export?" + window, adminToken, Map.of());
        assertThat(orderResp.getStatusCode()).as(csvBody(orderResp)).isEqualTo(HttpStatus.OK);
        byte[] orderBytes = orderResp.getBody() == null ? new byte[0] : orderResp.getBody();
        assertThat(hasUtf8Bom(orderBytes)).isTrue();
        assertThat(orderResp.getHeaders().getContentType()).isNotNull();
        assertThat(orderResp.getHeaders().getContentType().getSubtype()).isEqualTo("csv");
        String disposition = orderResp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertThat(disposition).isNotNull().startsWith("attachment;").contains(".csv");
        String orderCsv = new String(orderBytes, StandardCharsets.UTF_8);
        assertThat(orderCsv).contains(",123.45,");

        // 订单行导出：SKU 名称含逗号/双引号/换行/公式前缀 -> RFC-4180 双引号转义 + 前置单引号
        clearRateLimits(tenantId);
        ResponseEntity<byte[]> itemResp = httpGetBytes(
                "/api/tenant/v1/orders/items/export?" + window, adminToken, Map.of());
        assertThat(itemResp.getStatusCode()).as(csvBody(itemResp)).isEqualTo(HttpStatus.OK);
        String itemCsv = csvBody(itemResp);
        assertThat(itemCsv).contains("\"'=CMD(),\"\"quoted\"\"\nline2\"");

        // 分润明细导出：分润比例为百分比且保留 2 位小数
        clearRateLimits(tenantId);
        ResponseEntity<byte[]> commissionResp = httpGetBytes(
                "/api/tenant/v1/commission/records/export?" + window, adminToken, Map.of());
        assertThat(commissionResp.getStatusCode()).as(csvBody(commissionResp)).isEqualTo(HttpStatus.OK);
        String commissionCsv = csvBody(commissionResp);
        assertThat(commissionCsv).contains(",100.00,12.50%,12.50,0.00,");

        // 流水导出：负数金额按元输出，不被误加单引号
        clearRateLimits(tenantId);
        ResponseEntity<byte[]> ledgerResp = httpGetBytes(
                "/api/tenant/v1/settlement/ledger/export?" + window, adminToken, Map.of());
        assertThat(ledgerResp.getStatusCode()).as(csvBody(ledgerResp)).isEqualTo(HttpStatus.OK);
        String ledgerCsv = csvBody(ledgerResp);
        assertThat(ledgerCsv).contains(",-5.00,");
        assertThat(ledgerCsv).doesNotContain("'-5.00");

        // 提现导出：仅含脱敏收款信息，不含明文卡号/手机号与密文；驳回原因 +1+1 前置单引号
        clearRateLimits(tenantId);
        ResponseEntity<byte[]> withdrawalResp = httpGetBytes(
                "/api/tenant/v1/settlement/withdrawals/export?" + window, adminToken, Map.of());
        assertThat(withdrawalResp.getStatusCode()).as(csvBody(withdrawalResp)).isEqualTo(HttpStatus.OK);
        String withdrawalCsv = csvBody(withdrawalResp);
        assertThat(withdrawalCsv).contains(maskedPayee, "'+1+1");
        assertThat(withdrawalCsv).doesNotContain(plaintextCard, plaintextMobile, encryptedPayee);
    }

    private TenantFixture createTenant(String tenantCode) {
        String adminUsername = "adm_" + tenantCode.toLowerCase();
        TenantSettingSnapshot setting = new TenantSettingSnapshot(0L, false, false, 7, 2, 0L, 0, 0L);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                tenantCode, "导出集成测试-" + tenantCode, null, null, adminUsername, PASSWORD, null, setting),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(result.tenantId());
        tenantCodes.put(result.tenantId(), result.tenantCode());
        return new TenantFixture(result.tenantId(), result.tenantCode(), result.adminUsername());
    }

    private TierView createTier(long tenantId) {
        return inTenant(tenantId, () -> tenantTierService.createTier(new CreateTierCommand("T1", "一级", 1, null)));
    }

    private DistributorDetailView createDist(long tenantId, String mobile, long tierId) {
        return inTenant(tenantId, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand(mobile, PASSWORD, "nick-" + mobile.substring(7), null, tierId),
                OPERATOR_ID, CLIENT_IP));
    }

    private void createTenantUser(long tenantId, String username, String roleCode) {
        Long roleId = jdbcTemplate.queryForObject(
                "SELECT id FROM tnt_role WHERE tenant_id = ? AND role_code = ?", Long.class, tenantId, roleCode);
        inTenant(tenantId, () -> tenantUserService.createUser(
                new CreateTenantUserCommand(username, PASSWORD, null, List.of(roleId)), OPERATOR_ID, CLIENT_IP));
    }

    private long seedOrder(long tenantId, String orderNo, long distributorId, long totalPaidAmount,
                           LocalDateTime createdAt) {
        long id = nextId();
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update("INSERT INTO ord_distribution_order "
                        + "(id, tenant_id, order_no, external_order_no, channel_code, distributor_id, "
                        + "is_self_purchase, total_paid_amount, freight_amount, commissionable_amount, "
                        + "refunded_amount, order_status, settlement_hold, paid_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'MALL', ?, 0, ?, 0, ?, 0, 'PAID', 0, ?, ?, ?)",
                id, tenantId, orderNo, "EXT-" + orderNo, distributorId, totalPaidAmount, totalPaidAmount,
                ts, ts, ts);
        return id;
    }

    private void seedOrderItem(long tenantId, long orderId, String skuName, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update("INSERT INTO ord_order_item "
                        + "(id, tenant_id, order_id, external_item_id, external_sku_id, sku_name, quantity, "
                        + "paid_amount, commissionable_amount, refunded_quantity, refunded_amount, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 1, 12345, 12345, 0, 0, ?, ?)",
                nextId(), tenantId, orderId, "ITEM-" + orderId, "SKU-" + orderId, skuName, ts, ts);
    }

    private void seedCommissionRecord(long tenantId, long orderId, long distributorId, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update("INSERT INTO cms_commission_record "
                        + "(id, tenant_id, order_id, order_item_id, beneficiary_distributor_id, commission_type, "
                        + "depth_level, commissionable_amount, rate_bps, commission_amount, reversed_amount, "
                        + "status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'DIRECT', 1, 10000, 1250, 1250, 0, 'SETTLED', ?, ?)",
                nextId(), tenantId, orderId, orderId, distributorId, ts, ts);
    }

    private void seedLedgerEntry(long tenantId, long distributorId, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        long id = nextId();
        jdbcTemplate.update("INSERT INTO stl_ledger_entry "
                        + "(id, tenant_id, account_id, distributor_id, idempotency_key, biz_type, biz_no, bucket, "
                        + "delta_amount, balance_before, balance_after, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'WITHDRAW_FREEZE', ?, 'WITHDRAWABLE', -500, 500, 0, ?, ?)",
                id, tenantId, distributorId, distributorId, "IDEM-" + id, "BIZ-" + id, ts, ts);
    }

    private void seedWithdrawal(long tenantId, long distributorId, String encryptedPayee, String maskedPayee,
                                String rejectReason, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update("INSERT INTO stl_withdrawal_request "
                        + "(id, tenant_id, withdraw_no, distributor_id, account_id, apply_amount, fee_amount, "
                        + "actual_amount, payout_channel, payee_info_encrypted, payee_info_masked, status, "
                        + "reject_or_terminate_reason, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, 12345, 100, 12245, 'BANK', ?, ?, 'REJECTED', ?, ?, ?)",
                nextId(), tenantId, "WD-" + tenantId + "-" + nextId(), distributorId, distributorId,
                encryptedPayee, maskedPayee, rejectReason, ts, ts);
    }

    private String loginTenant(String tenantCode, String username) {
        ResponseEntity<String> resp = httpPost("/api/tenant/v1/auth/login", null,
                json(Map.of("tenantCode", tenantCode, "username", username, "password", PASSWORD)));
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        return readJson(resp.getBody()).path("data").path("token").asText();
    }

    private String loginDistributor(String tenantCode, String mobile) {
        ResponseEntity<String> resp = httpPost("/api/distributor/v1/auth/login", null,
                json(Map.of("tenantCode", tenantCode, "mobile", mobile, "password", PASSWORD)));
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        return readJson(resp.getBody()).path("data").path("token").asText();
    }

    private ResponseEntity<String> httpPost(String path, String token, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return restTemplate.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> httpGetString(String path, String token) {
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(null, bearer(token)), String.class);
    }

    private ResponseEntity<byte[]> httpGetBytes(String path, String token, Map<String, String> extraHeaders) {
        HttpHeaders headers = bearer(token);
        extraHeaders.forEach(headers::set);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(null, headers), byte[].class);
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private void clearRateLimits(long tenantId) {
        deleteKeys("dms:export:rl:tenant:" + tenantId + ":*");
        deleteKeys("dms:export:rl:distributor:" + tenantId + ":*");
    }

    private void deleteKeys(String pattern) {
        Set<String> keys = redisTemplate.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    private String csvBody(ResponseEntity<byte[]> resp) {
        return resp.getBody() == null ? "" : new String(resp.getBody(), StandardCharsets.UTF_8);
    }

    private static boolean hasUtf8Bom(byte[] bytes) {
        return bytes.length >= 3
                && bytes[0] == (byte) 0xEF
                && bytes[1] == (byte) 0xBB
                && bytes[2] == (byte) 0xBF;
    }

    private JsonNode readJson(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid JSON: " + body, e);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON serialization failed", e);
        }
    }

    private static <T> T inTenant(long tenantId, Supplier<T> action) {
        return TenantContext.runInTenant(tenantId, action);
    }

    private static long nextId() {
        return ID_SEQ.incrementAndGet();
    }

    private static String nextMobile() {
        long seq = ID_SEQ.incrementAndGet();
        return "138" + String.format("%08d", Math.floorMod(seq, 100_000_000L));
    }

    private static String uniqueSuffix() {
        String raw = Long.toString(System.nanoTime(), 36).toUpperCase();
        return raw.length() > 8 ? raw.substring(raw.length() - 8) : raw;
    }

    private record TenantFixture(long tenantId, String tenantCode, String adminUsername) {
    }
}
