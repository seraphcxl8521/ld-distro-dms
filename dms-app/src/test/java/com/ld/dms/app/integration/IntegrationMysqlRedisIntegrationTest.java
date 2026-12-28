package com.ld.dms.app.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.integration.api.PayoutExecuteCommand;
import com.ld.dms.integration.api.PayoutExecuteResult;
import com.ld.dms.integration.api.PayoutGatewayFacade;
import com.ld.dms.integration.api.PayoutGatewayStatus;
import com.ld.dms.integration.api.PayoutQueryCommand;
import com.ld.dms.integration.api.PayoutQueryResult;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.domain.TenantStatus;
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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 外部集成防腐层真实 MySQL 8.0 + Redis 端到端集成测试（对应设计文档 011 验收场景）。
 * 由 {@code make verify-integration} 触发（依赖 {@code make demo-up} 拉起的本地容器）。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dms.order.settlement-scan-delay-ms=3600000",
                "dms.order.settlement-scan-initial-delay-ms=3600000"
        })
class IntegrationMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "Test123456";
    private static final String CHANNELS_PATH = "/api/tenant/v1/integration/channels";
    private static final String CALLBACKS_PATH = "/api/tenant/v1/integration/callbacks";

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private PayoutGatewayFacade payoutGatewayFacade;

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
    private final List<String> issuedTokens = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String token : issuedTokens) {
            try {
                HttpHeaders headers = new HttpHeaders();
                headers.set("Authorization", "Bearer " + token);
                restTemplate.exchange("/api/tenant/v1/auth/logout", HttpMethod.POST,
                        new HttpEntity<>(headers), String.class);
            } catch (RuntimeException ignored) {
                // best-effort session cleanup
            }
        }
        issuedTokens.clear();
        TenantContext.clear();
        for (Long tenantId : createdTenantIds) {
            jdbcTemplate.update("DELETE FROM int_callback_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM int_channel_config WHERE tenant_id = ?", tenantId);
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
            Set<String> nonceKeys = redisTemplate.keys("dms:open:nonce:" + tenantId + ":*");
            if (nonceKeys != null && !nonceKeys.isEmpty()) {
                redisTemplate.delete(nonceKeys);
            }
        }
        createdTenantIds.clear();
        tenantCodes.clear();
    }

    @Test
    void tenantChannelLifecycleAndUniqueness() {
        String suffix = uniqueSuffix();
        String tenantACode = "I31A_" + suffix;
        long tenantA = createTenant(tenantACode, "I31A");
        String tokenA = loginTenant(tenantACode, adminUsername(tenantACode));

        // 1) 创建 MALL_WEBHOOK：一次性返回高熵 appKey 与 plainSecret
        String mallCode = "MALL" + suffix;
        ResponseEntity<String> createResp = postJson(CHANNELS_PATH,
                "{\"channelType\":\"MALL_WEBHOOK\",\"channelCode\":\"" + mallCode + "\"}", tokenA);
        assertThat(createResp.getStatusCode()).as(createResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode created = data(createResp);
        JsonNode createdChannel = created.path("channel");
        long channelId = createdChannel.path("id").asLong();
        String appKey = createdChannel.path("appKey").asText();
        String plainSecret = created.path("plainSecret").asText();
        assertThat(appKey).startsWith("ak_");
        assertThat(plainSecret).matches("[0-9a-f]{64}");
        assertThat(createdChannel.path("secretConfigured").asBoolean()).isTrue();
        assertThat(createdChannel.has("secret")).isFalse();
        assertThat(createdChannel.has("secretEncrypted")).isFalse();
        assertThat(createdChannel.has("plainSecret")).isFalse();

        String ciphertext = jdbcTemplate.queryForObject(
                "SELECT secret_encrypted FROM int_channel_config WHERE id = ?", String.class, channelId);
        assertThat(ciphertext).startsWith("v1:").doesNotContain(plainSecret);
        assertThat(createResp.getBody()).doesNotContain(ciphertext);

        // 2) 列表与详情不回显任何明文或密文密钥
        ResponseEntity<String> listResp = getJson(CHANNELS_PATH, tokenA);
        assertThat(listResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(data(listResp)).hasSize(1);
        assertThat(data(listResp).get(0).path("secretConfigured").asBoolean()).isTrue();
        assertThat(data(listResp).get(0).has("secret")).isFalse();
        assertThat(data(listResp).get(0).has("secretEncrypted")).isFalse();
        assertThat(listResp.getBody()).doesNotContain(plainSecret).doesNotContain(ciphertext)
                .doesNotContain("secretEncrypted");

        ResponseEntity<String> detailResp = getJson(CHANNELS_PATH + "/" + channelId, tokenA);
        assertThat(detailResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(data(detailResp).path("id").asLong()).isEqualTo(channelId);
        assertThat(detailResp.getBody()).doesNotContain(plainSecret).doesNotContain(ciphertext)
                .doesNotContain("secretEncrypted");

        // 3) 创建 PAYOUT_WECHAT：永不回显 plainSecret
        String payoutCode = "PAYOUT" + suffix;
        String payoutAppKey = "wx-app-" + suffix;
        String payoutSecret = "wx-secret-" + suffix;
        ResponseEntity<String> payoutResp = postJson(CHANNELS_PATH,
                "{\"channelType\":\"PAYOUT_WECHAT\",\"channelCode\":\"" + payoutCode + "\","
                        + "\"appKey\":\"" + payoutAppKey + "\",\"secret\":\"" + payoutSecret + "\"}", tokenA);
        assertThat(payoutResp.getStatusCode()).as(payoutResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode payoutCreated = data(payoutResp);
        long payoutChannelId = payoutCreated.path("channel").path("id").asLong();
        assertThat(payoutCreated.has("plainSecret")).isFalse();
        assertThat(payoutCreated.path("channel").path("secretConfigured").asBoolean()).isTrue();
        assertThat(payoutResp.getBody()).doesNotContain(payoutSecret).doesNotContain("v1:");
        String payoutCipherBefore = jdbcTemplate.queryForObject(
                "SELECT secret_encrypted FROM int_channel_config WHERE id = ?", String.class, payoutChannelId);
        assertThat(payoutCipherBefore).startsWith("v1:").doesNotContain(payoutSecret);

        // 4) 更新留空 secret 保持原密文
        ResponseEntity<String> updateResp = putJson(CHANNELS_PATH + "/" + payoutChannelId,
                "{\"appKey\":\"" + payoutAppKey + "\",\"secret\":\"\"}", tokenA);
        assertThat(updateResp.getStatusCode()).as(updateResp.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(data(updateResp).path("appKey").asText()).isEqualTo(payoutAppKey);
        assertThat(data(updateResp).path("secretConfigured").asBoolean()).isTrue();
        assertThat(updateResp.getBody()).doesNotContain(payoutSecret).doesNotContain(payoutCipherBefore);
        String payoutCipherAfter = jdbcTemplate.queryForObject(
                "SELECT secret_encrypted FROM int_channel_config WHERE id = ?", String.class, payoutChannelId);
        assertThat(payoutCipherAfter).isEqualTo(payoutCipherBefore);

        // 5) 同租户重复 channel_code -> 409
        ResponseEntity<String> dupCodeResp = postJson(CHANNELS_PATH,
                "{\"channelType\":\"MALL_WEBHOOK\",\"channelCode\":\"" + mallCode + "\"}", tokenA);
        assertThat(dupCodeResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json(dupCodeResp).path("code").asInt()).isEqualTo(40900);

        // 6) 跨租户同 (channel_type, app_key) -> 409
        String tenantBCode = "I31B_" + suffix;
        createTenant(tenantBCode, "I31B");
        String tokenB = loginTenant(tenantBCode, adminUsername(tenantBCode));
        ResponseEntity<String> crossTenantResp = postJson(CHANNELS_PATH,
                "{\"channelType\":\"PAYOUT_WECHAT\",\"channelCode\":\"PAYOUTB" + suffix + "\","
                        + "\"appKey\":\"" + payoutAppKey + "\",\"secret\":\"other-secret\"}", tokenB);
        assertThat(crossTenantResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json(crossTenantResp).path("code").asInt()).isEqualTo(40900);
    }

    @Test
    void openCallbackForwardReverseChainAndIdempotentReplay() {
        Fixture fx = setupWebhookTenant("I31C");
        String suffix = uniqueSuffix();
        String extOrderNo = "EXT-CHAIN-" + suffix;

        String paidBody = "{\"externalOrderNo\":\"" + extOrderNo + "\","
                + "\"directDistributorId\":" + fx.distributorId() + ","
                + "\"buyerExternalId\":\"BUYER-1\",\"buyerMobile\":\"13800138000\","
                + "\"isSelfPurchase\":false,\"totalPaidAmount\":10000,\"freightAmount\":500,"
                + "\"items\":[{\"externalItemId\":\"ITEM-1\",\"externalSkuId\":\"SKU-1\","
                + "\"externalCategoryId\":\"CAT-1\",\"skuName\":\"Item A\",\"quantity\":2,"
                + "\"paidAmount\":9500,\"commissionableAmount\":9000}]}";
        String paidEventId = "evt-paid-" + suffix;

        ResponseEntity<String> paidResp = openPost("/api/open/v1/orders/paid", paidBody,
                fx.appKey(), fx.plainSecret(), paidEventId, newNonce());
        assertThat(paidResp.getStatusCode()).as(paidResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode paidData = data(paidResp);
        assertThat(paidData.path("eventId").asText()).isEqualTo(paidEventId);
        assertThat(paidData.path("eventType").asText()).isEqualTo("ORDER_PAID");
        assertThat(paidData.path("orderStatus").asText()).isEqualTo("PAID");
        assertThat(paidData.path("idempotentReplay").asBoolean()).isFalse();
        long orderId = paidData.path("orderId").asLong();
        String orderNo = paidData.path("orderNo").asText();
        assertThat(orderId).isPositive();
        assertThat(orderNo).startsWith("ORD");

        Map<String, Object> orderRow = jdbcTemplate.queryForMap(
                "SELECT * FROM ord_distribution_order WHERE tenant_id = ? AND id = ?", fx.tenantId(), orderId);
        assertThat(orderRow.get("external_order_no")).isEqualTo(extOrderNo);
        assertThat(orderRow.get("channel_code")).isEqualTo(fx.channelCode());
        assertThat(orderRow.get("order_status")).isEqualTo("PAID");
        assertThat(((Number) orderRow.get("commissionable_amount")).longValue()).isEqualTo(9000L);

        Map<String, Object> paidLog = jdbcTemplate.queryForMap(
                "SELECT * FROM int_callback_log WHERE tenant_id = ? AND event_id = ?", fx.tenantId(), paidEventId);
        assertThat(paidLog.get("process_status")).isEqualTo("PROCESSED");
        assertThat(paidLog.get("event_type")).isEqualTo("ORDER_PAID");
        String sanitizedPayload = text(paidLog.get("payload_json"));
        assertThat(sanitizedPayload).doesNotContain("13800138000").contains("***").contains(extOrderNo);

        // 相同 X-Event-Id（新 Nonce/Timestamp）幂等重放，不重复落单
        ResponseEntity<String> replayResp = openPost("/api/open/v1/orders/paid", paidBody,
                fx.appKey(), fx.plainSecret(), paidEventId, newNonce());
        assertThat(replayResp.getStatusCode()).as(replayResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode replayData = data(replayResp);
        assertThat(replayData.path("idempotentReplay").asBoolean()).isTrue();
        assertThat(replayData.path("orderId").asLong()).isEqualTo(orderId);
        assertThat(replayData.path("orderNo").asText()).isEqualTo(orderNo);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ord_distribution_order WHERE tenant_id = ? AND external_order_no = ?",
                Integer.class, fx.tenantId(), extOrderNo)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM int_callback_log WHERE tenant_id = ? AND event_id = ?",
                Integer.class, fx.tenantId(), paidEventId)).isEqualTo(1);

        String fulfillmentBody = "{\"externalOrderNo\":\"" + extOrderNo + "\"}";
        ResponseEntity<String> shippedResp = openPost("/api/open/v1/orders/shipped", fulfillmentBody,
                fx.appKey(), fx.plainSecret(), "evt-shipped-" + suffix, newNonce());
        assertThat(shippedResp.getStatusCode()).as(shippedResp.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(data(shippedResp).path("orderStatus").asText()).isEqualTo("SHIPPED");

        ResponseEntity<String> receivedResp = openPost("/api/open/v1/orders/received", fulfillmentBody,
                fx.appKey(), fx.plainSecret(), "evt-received-" + suffix, newNonce());
        assertThat(receivedResp.getStatusCode()).as(receivedResp.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(data(receivedResp).path("orderStatus").asText()).isEqualTo("RECEIVED");

        String reverseNo = "REV-CHAIN-" + suffix;
        String reverseBody = "{\"externalOrderNo\":\"" + extOrderNo + "\","
                + "\"externalReverseNo\":\"" + reverseNo + "\",\"reverseType\":\"REFUND_ONLY\",\"refundAmount\":2000}";
        ResponseEntity<String> applyResp = openPost("/api/open/v1/orders/reverse/apply", reverseBody,
                fx.appKey(), fx.plainSecret(), "evt-rev-apply-" + suffix, newNonce());
        assertThat(applyResp.getStatusCode()).as(applyResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode applyData = data(applyResp);
        assertThat(applyData.path("reverseStatus").asText()).isEqualTo("PROCESSING");
        assertThat(applyData.path("orderStatus").asText()).isEqualTo("RECEIVED");
        assertThat(applyData.path("reverseOrderId").asLong()).isPositive();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM ord_reverse_order WHERE tenant_id = ? AND external_reverse_no = ?",
                String.class, fx.tenantId(), reverseNo)).isEqualTo("PROCESSING");

        ResponseEntity<String> refundResp = openPost("/api/open/v1/orders/reverse/refund", reverseBody,
                fx.appKey(), fx.plainSecret(), "evt-rev-refund-" + suffix, newNonce());
        assertThat(refundResp.getStatusCode()).as(refundResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode refundData = data(refundResp);
        assertThat(refundData.path("reverseStatus").asText()).isEqualTo("REFUNDED");
        assertThat(refundData.path("orderStatus").asText()).isEqualTo("RECEIVED");
        Map<String, Object> reverseRow = jdbcTemplate.queryForMap(
                "SELECT status, refunded_at FROM ord_reverse_order WHERE tenant_id = ? AND external_reverse_no = ?",
                fx.tenantId(), reverseNo);
        assertThat(reverseRow.get("status")).isEqualTo("REFUNDED");
        assertThat(reverseRow.get("refunded_at")).isNotNull();
        Map<String, Object> refundedOrder = jdbcTemplate.queryForMap(
                "SELECT order_status, refunded_amount, settlement_hold FROM ord_distribution_order WHERE id = ?",
                orderId);
        assertThat(refundedOrder.get("order_status")).isEqualTo("RECEIVED");
        assertThat(((Number) refundedOrder.get("refunded_amount")).longValue()).isEqualTo(2000L);
        assertThat(((Boolean) refundedOrder.get("settlement_hold"))).isFalse();

        // 租户后台只读查询
        ResponseEntity<String> listResp = getJson(
                CALLBACKS_PATH + "?channelCode=" + fx.channelCode(), fx.token());
        assertThat(listResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode listData = data(listResp);
        assertThat(listData.path("total").asLong()).isEqualTo(5);
        assertThat(listData.path("items").size()).isEqualTo(5);
        for (JsonNode item : listData.path("items")) {
            assertThat(item.path("processStatus").asText()).isEqualTo("PROCESSED");
            assertThat(item.has("payloadJson")).isFalse();
        }

        ResponseEntity<String> paidListResp = getJson(
                CALLBACKS_PATH + "?eventType=ORDER_PAID&eventId=" + paidEventId, fx.token());
        assertThat(paidListResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(data(paidListResp).path("total").asLong()).isEqualTo(1);
        long logId = data(paidListResp).path("items").get(0).path("id").asLong();

        ResponseEntity<String> detailResp = getJson(CALLBACKS_PATH + "/" + logId, fx.token());
        assertThat(detailResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode detail = data(detailResp);
        assertThat(detail.path("eventId").asText()).isEqualTo(paidEventId);
        assertThat(detail.path("processStatus").asText()).isEqualTo("PROCESSED");
        assertThat(detail.path("payloadJson").asText()).doesNotContain("13800138000").contains("***");
        assertThat(readJson(detail.path("resultSummaryJson").asText()).path("orderId").asLong()).isEqualTo(orderId);
    }

    @Test
    void outOfOrderFailureLeavesFailedLogAndRetryWithOriginalEventIdSucceeds() {
        Fixture fx = setupWebhookTenant("I31D");
        String suffix = uniqueSuffix();
        String extOrderNo = "EXT-RETRY-" + suffix;
        String shippedEventId = "evt-shipped-fail-" + suffix;
        String fulfillmentBody = "{\"externalOrderNo\":\"" + extOrderNo + "\"}";

        // 订单尚未落单时先推发货 -> 404，且独立事务留痕 FAILED
        ResponseEntity<String> failedResp = openPost("/api/open/v1/orders/shipped", fulfillmentBody,
                fx.appKey(), fx.plainSecret(), shippedEventId, newNonce());
        assertThat(failedResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json(failedResp).path("code").asInt()).isEqualTo(40400);

        Map<String, Object> failedLog = jdbcTemplate.queryForMap(
                "SELECT * FROM int_callback_log WHERE tenant_id = ? AND event_id = ?", fx.tenantId(), shippedEventId);
        assertThat(failedLog.get("process_status")).isEqualTo("FAILED");
        assertThat(failedLog.get("event_type")).isEqualTo("ORDER_SHIPPED");
        String errorMessage = text(failedLog.get("error_message"));
        assertThat(errorMessage).isNotBlank();
        assertThat(errorMessage.length()).isLessThanOrEqualTo(500);

        // 补推支付成功
        String paidBody = "{\"externalOrderNo\":\"" + extOrderNo + "\","
                + "\"directDistributorId\":" + fx.distributorId() + ","
                + "\"buyerExternalId\":\"BUYER-RETRY\",\"isSelfPurchase\":false,"
                + "\"totalPaidAmount\":3000,\"freightAmount\":0,"
                + "\"items\":[{\"externalItemId\":\"ITEM-R\",\"externalSkuId\":\"SKU-R\",\"skuName\":\"Item R\",\"quantity\":1,"
                + "\"paidAmount\":3000,\"commissionableAmount\":3000}]}";
        ResponseEntity<String> paidResp = openPost("/api/open/v1/orders/paid", paidBody,
                fx.appKey(), fx.plainSecret(), "evt-paid-retry-" + suffix, newNonce());
        assertThat(paidResp.getStatusCode()).as(paidResp.getBody()).isEqualTo(HttpStatus.OK);
        long orderId = data(paidResp).path("orderId").asLong();

        // 携带原 X-Event-Id（新 Nonce/Timestamp）重试发货 -> 200 且日志转为 PROCESSED
        ResponseEntity<String> retryResp = openPost("/api/open/v1/orders/shipped", fulfillmentBody,
                fx.appKey(), fx.plainSecret(), shippedEventId, newNonce());
        assertThat(retryResp.getStatusCode()).as(retryResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode retryData = data(retryResp);
        assertThat(retryData.path("eventId").asText()).isEqualTo(shippedEventId);
        assertThat(retryData.path("orderStatus").asText()).isEqualTo("SHIPPED");
        assertThat(retryData.path("idempotentReplay").asBoolean()).isFalse();

        Map<String, Object> retriedLog = jdbcTemplate.queryForMap(
                "SELECT * FROM int_callback_log WHERE tenant_id = ? AND event_id = ?", fx.tenantId(), shippedEventId);
        assertThat(retriedLog.get("process_status")).isEqualTo("PROCESSED");
        assertThat(retriedLog.get("error_message")).isNull();
        assertThat(text(retriedLog.get("extra_json"))).contains(String.valueOf(orderId));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_status FROM ord_distribution_order WHERE id = ?", String.class, orderId))
                .isEqualTo("SHIPPED");
    }

    @Test
    void securityDefensesRejectTamperedExpiredReplayedRotatedAndSuspended() {
        Fixture fx = setupWebhookTenant("I31E");
        String suffix = uniqueSuffix();
        String extOrderNo = "EXT-SEC-" + suffix;

        String paidBody = "{\"externalOrderNo\":\"" + extOrderNo + "\","
                + "\"directDistributorId\":" + fx.distributorId() + ","
                + "\"buyerExternalId\":\"BUYER-SEC\",\"isSelfPurchase\":false,"
                + "\"totalPaidAmount\":5000,\"freightAmount\":0,"
                + "\"items\":[{\"externalItemId\":\"ITEM-S\",\"externalSkuId\":\"SKU-S\",\"skuName\":\"Item S\",\"quantity\":1,"
                + "\"paidAmount\":5000,\"commissionableAmount\":5000}]}";
        ResponseEntity<String> paidResp = openPost("/api/open/v1/orders/paid", paidBody,
                fx.appKey(), fx.plainSecret(), "evt-sec-paid-" + suffix, newNonce());
        assertThat(paidResp.getStatusCode()).as(paidResp.getBody()).isEqualTo(HttpStatus.OK);

        // 1) 篡改请求体签名 -> 401 且不写回调日志
        String signedBody = "{\"externalOrderNo\":\"" + extOrderNo + "\"}";
        String tamperedBody = "{\"externalOrderNo\":\"EXT-TAMPERED-" + suffix + "\"}";
        String tamperEventId = "evt-tamper-" + suffix;
        String tamperNonce = newNonce();
        String tamperTs = String.valueOf(Instant.now().getEpochSecond());
        String tamperSig = sign(fx.plainSecret(), "POST", "/api/open/v1/orders/shipped", tamperTs, tamperNonce, signedBody);
        ResponseEntity<String> tamperedResp = openPostWithSignature("/api/open/v1/orders/shipped", tamperedBody,
                fx.appKey(), tamperEventId, tamperNonce, tamperTs, tamperSig);
        assertThat(tamperedResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(json(tamperedResp).path("code").asInt()).isEqualTo(40100);
        assertThat(callbackLogCount(fx.tenantId(), tamperEventId)).isZero();

        // 2) 过期时间戳（> 300s）-> 401
        String expiredEventId = "evt-expired-" + suffix;
        ResponseEntity<String> expiredResp = openPostAt("/api/open/v1/orders/shipped", signedBody,
                fx.appKey(), fx.plainSecret(), expiredEventId, newNonce(),
                Instant.now().getEpochSecond() - 3600);
        assertThat(expiredResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(callbackLogCount(fx.tenantId(), expiredEventId)).isZero();

        // 3) 重放同一个 X-Nonce -> 401（Redis Nonce 生效）
        String reusedNonce = newNonce();
        ResponseEntity<String> firstNonceResp = openPost("/api/open/v1/orders/shipped", signedBody,
                fx.appKey(), fx.plainSecret(), "evt-nonce-first-" + suffix, reusedNonce);
        assertThat(firstNonceResp.getStatusCode()).as(firstNonceResp.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(data(firstNonceResp).path("orderStatus").asText()).isEqualTo("SHIPPED");

        String replayNonceEventId = "evt-nonce-replay-" + suffix;
        ResponseEntity<String> replayNonceResp = openPost("/api/open/v1/orders/received", signedBody,
                fx.appKey(), fx.plainSecret(), replayNonceEventId, reusedNonce);
        assertThat(replayNonceResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(callbackLogCount(fx.tenantId(), replayNonceEventId)).isZero();
        Long nonceTtl = redisTemplate.getExpire(
                "dms:open:nonce:" + fx.tenantId() + ":" + fx.channelCode() + ":" + reusedNonce);
        assertThat(nonceTtl).isNotNull().isGreaterThan(0L);

        // 4) 轮换密钥后旧密钥立即 401，新密钥 200
        ResponseEntity<String> rotateResp = postJson(
                CHANNELS_PATH + "/" + fx.channelId() + "/rotate-secret", null, fx.token());
        assertThat(rotateResp.getStatusCode()).as(rotateResp.getBody()).isEqualTo(HttpStatus.OK);
        String newSecret = data(rotateResp).path("plainSecret").asText();
        assertThat(newSecret).matches("[0-9a-f]{64}").isNotEqualTo(fx.plainSecret());

        ResponseEntity<String> oldSecretResp = openPost("/api/open/v1/orders/received", signedBody,
                fx.appKey(), fx.plainSecret(), "evt-old-secret-" + suffix, newNonce());
        assertThat(oldSecretResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> newSecretResp = openPost("/api/open/v1/orders/received", signedBody,
                fx.appKey(), newSecret, "evt-new-secret-" + suffix, newNonce());
        assertThat(newSecretResp.getStatusCode()).as(newSecretResp.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(data(newSecretResp).path("orderStatus").asText()).isEqualTo("RECEIVED");

        // 5) 停用租户后有效签名回调 -> 403（40302）
        platformTenantService.updateTenantStatus(fx.tenantId(), TenantStatus.SUSPENDED, OPERATOR_ID, CLIENT_IP);
        String suspendedEventId = "evt-suspended-" + suffix;
        ResponseEntity<String> suspendedResp = openPost("/api/open/v1/orders/completed", signedBody,
                fx.appKey(), newSecret, suspendedEventId, newNonce());
        assertThat(suspendedResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(json(suspendedResp).path("code").asInt()).isEqualTo(40302);
        assertThat(callbackLogCount(fx.tenantId(), suspendedEventId)).isZero();
        platformTenantService.updateTenantStatus(fx.tenantId(), TenantStatus.ACTIVE, OPERATOR_ID, CLIENT_IP);
    }

    @Test
    void payoutGatewayThreeStateSimulation() {
        String suffix = uniqueSuffix();
        String tenantCode = "I31F_" + suffix;
        long tenantId = createTenant(tenantCode, "I31F");
        String token = loginTenant(tenantCode, adminUsername(tenantCode));

        String payoutCode = "WXPAY" + suffix;
        ResponseEntity<String> channelResp = postJson(CHANNELS_PATH,
                "{\"channelType\":\"PAYOUT_WECHAT\",\"channelCode\":\"" + payoutCode + "\","
                        + "\"appKey\":\"wx-key-" + suffix + "\",\"secret\":\"wx-secret-" + suffix + "\"}", token);
        assertThat(channelResp.getStatusCode()).as(channelResp.getBody()).isEqualTo(HttpStatus.OK);

        // SUCCESS
        String okNo = "PAY-OK-" + suffix;
        PayoutExecuteResult okResult = payoutGatewayFacade.executePayout(new PayoutExecuteCommand(
                tenantId, payoutCode, okNo, 1000L, "6222020000000001", "Zhang San", "payout test"));
        assertThat(okResult.status()).isEqualTo(PayoutGatewayStatus.SUCCESS);
        assertThat(okResult.channelTradeNo()).isEqualTo("SIM_TX_" + okNo);
        assertThat(okResult.failureCode()).isNull();
        PayoutQueryResult okQuery = payoutGatewayFacade.queryPayout(new PayoutQueryCommand(
                tenantId, payoutCode, okNo, okResult.channelTradeNo()));
        assertThat(okQuery.status()).isEqualTo(PayoutGatewayStatus.SUCCESS);

        // PENDING
        String pendingNo = "SIM_PENDING_" + suffix;
        PayoutExecuteResult pendingResult = payoutGatewayFacade.executePayout(new PayoutExecuteCommand(
                tenantId, payoutCode, pendingNo, 2000L, "6222020000000002", "Li Si", "payout test"));
        assertThat(pendingResult.status()).isEqualTo(PayoutGatewayStatus.PENDING);
        assertThat(pendingResult.channelTradeNo()).isNotBlank();
        PayoutQueryResult pendingQuery = payoutGatewayFacade.queryPayout(new PayoutQueryCommand(
                tenantId, payoutCode, pendingNo, pendingResult.channelTradeNo()));
        assertThat(pendingQuery.status()).isEqualTo(PayoutGatewayStatus.PENDING);
        PayoutQueryResult settledQuery = payoutGatewayFacade.queryPayout(new PayoutQueryCommand(
                tenantId, payoutCode, pendingNo, "SIM_TX_SETTLE"));
        assertThat(settledQuery.status()).isEqualTo(PayoutGatewayStatus.SUCCESS);

        // FAILED
        String failNo = "SIM_FAIL_" + suffix;
        PayoutExecuteResult failResult = payoutGatewayFacade.executePayout(new PayoutExecuteCommand(
                tenantId, payoutCode, failNo, 3000L, "6222020000000003", "Wang Wu", "payout test"));
        assertThat(failResult.status()).isEqualTo(PayoutGatewayStatus.FAILED);
        assertThat(failResult.channelTradeNo()).isNull();
        assertThat(failResult.failureCode()).isEqualTo("SIMULATED_REJECT");
        assertThat(failResult.failureReason()).isNotBlank();
        PayoutQueryResult failQuery = payoutGatewayFacade.queryPayout(new PayoutQueryCommand(
                tenantId, payoutCode, failNo, null));
        assertThat(failQuery.status()).isEqualTo(PayoutGatewayStatus.FAILED);
        assertThat(failQuery.failureCode()).isEqualTo("SIMULATED_REJECT");
    }

    private Fixture setupWebhookTenant(String prefix) {
        String suffix = uniqueSuffix();
        String tenantCode = prefix + "_" + suffix;
        long tenantId = createTenant(tenantCode, prefix);
        String token = loginTenant(tenantCode, adminUsername(tenantCode));

        TierView tier = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "Level 1", 1, null)));
        DistributorDetailView distributor = inTenant(tenantId, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand("139" + uniqueDigits8(), PASSWORD, "dist", null, tier.id()),
                OPERATOR_ID, CLIENT_IP));

        String channelCode = "MALL" + suffix;
        ResponseEntity<String> channelResp = postJson(CHANNELS_PATH,
                "{\"channelType\":\"MALL_WEBHOOK\",\"channelCode\":\"" + channelCode + "\"}", token);
        assertThat(channelResp.getStatusCode()).as(channelResp.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode created = data(channelResp);
        return new Fixture(tenantId, token, created.path("channel").path("id").asLong(), channelCode,
                created.path("channel").path("appKey").asText(), created.path("plainSecret").asText(),
                distributor.id());
    }

    private long createTenant(String tenantCode, String label) {
        TenantSettingSnapshot setting = new TenantSettingSnapshot(0L, false, false, 7, 2, 0L, 0, 0L);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                tenantCode, "Integration " + label, null, null, adminUsername(tenantCode), PASSWORD, null, setting),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(result.tenantId());
        tenantCodes.put(result.tenantId(), result.tenantCode());
        return result.tenantId();
    }

    private String loginTenant(String tenantCode, String username) {
        ResponseEntity<String> resp = postJson("/api/tenant/v1/auth/login",
                "{\"tenantCode\":\"" + tenantCode + "\",\"username\":\"" + username + "\","
                        + "\"password\":\"" + PASSWORD + "\"}", null);
        assertThat(resp.getStatusCode()).as("tenant login: %s", resp.getBody()).isEqualTo(HttpStatus.OK);
        String token = data(resp).path("token").asText();
        assertThat(token).isNotBlank();
        issuedTokens.add(token);
        return token;
    }

    private ResponseEntity<String> openPost(String path, String body, String appKey, String secret,
                                            String eventId, String nonce) {
        return openPostAt(path, body, appKey, secret, eventId, nonce, Instant.now().getEpochSecond());
    }

    private ResponseEntity<String> openPostAt(String path, String body, String appKey, String secret,
                                              String eventId, String nonce, long timestamp) {
        String ts = Long.toString(timestamp);
        String signature = sign(secret, "POST", path, ts, nonce, body);
        return openPostWithSignature(path, body, appKey, eventId, nonce, ts, signature);
    }

    private ResponseEntity<String> openPostWithSignature(String path, String body, String appKey,
                                                         String eventId, String nonce, String timestamp,
                                                         String signature) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-App-Key", appKey);
        headers.set("X-Timestamp", timestamp);
        headers.set("X-Nonce", nonce);
        headers.set("X-Event-Id", eventId);
        headers.set("X-Signature", signature);
        return restTemplate.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private static String sign(String secret, String method, String path, String timestamp, String nonce, String body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String bodyHash = HexFormat.of().formatHex(digest.digest(body.getBytes(StandardCharsets.UTF_8)));
            String canonical = method.toUpperCase(Locale.ROOT) + "\n" + path + "\n" + timestamp + "\n"
                    + nonce + "\n" + bodyHash;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign open callback request", e);
        }
    }

    private ResponseEntity<String> postJson(String path, String body, String token) {
        return exchange(path, HttpMethod.POST, body, token);
    }

    private ResponseEntity<String> putJson(String path, String body, String token) {
        return exchange(path, HttpMethod.PUT, body, token);
    }

    private ResponseEntity<String> getJson(String path, String token) {
        return exchange(path, HttpMethod.GET, null, token);
    }

    private ResponseEntity<String> exchange(String path, HttpMethod method, String body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.set("Authorization", "Bearer " + token);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private JsonNode json(ResponseEntity<String> response) {
        try {
            return objectMapper.readTree(response.getBody());
        } catch (Exception e) {
            throw new IllegalStateException("Response is not valid JSON: " + response.getBody(), e);
        }
    }

    private JsonNode data(ResponseEntity<String> response) {
        return json(response).path("data");
    }

    private JsonNode readJson(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid JSON: " + json, e);
        }
    }

    private int callbackLogCount(long tenantId, String eventId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM int_callback_log WHERE tenant_id = ? AND event_id = ?",
                Integer.class, tenantId, eventId);
        return count == null ? 0 : count;
    }

    private static String text(Object value) {
        if (value instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return value == null ? null : String.valueOf(value);
    }

    private static <T> T inTenant(long tenantId, Supplier<T> action) {
        return TenantContext.runInTenant(tenantId, action);
    }

    private static String adminUsername(String tenantCode) {
        return "admin_" + tenantCode.toLowerCase(Locale.ROOT);
    }

    private static String newNonce() {
        return "nonce-" + UUID.randomUUID();
    }

    private static String uniqueSuffix() {
        String raw = Long.toString(System.nanoTime(), 36).toUpperCase(Locale.ROOT);
        return raw.length() > 10 ? raw.substring(raw.length() - 10) : raw;
    }

    private static String uniqueDigits8() {
        return String.format("%08d", Math.floorMod(System.nanoTime(), 100_000_000L));
    }

    private record Fixture(long tenantId, String token, long channelId, String channelCode,
                           String appKey, String plainSecret, long distributorId) {
    }
}
