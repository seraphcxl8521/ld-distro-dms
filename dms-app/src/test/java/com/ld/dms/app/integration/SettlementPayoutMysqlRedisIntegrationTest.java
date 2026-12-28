package com.ld.dms.app.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.scheduler.PayoutQueryScheduler;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.settlement.api.PayoutChannelOutcome;
import com.ld.dms.settlement.api.PayoutChannelPort;
import com.ld.dms.settlement.api.PayoutQueryResult;
import com.ld.dms.settlement.api.PayoutSubmitResult;
import com.ld.dms.settlement.application.ledger.SettlementLedgerService;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.application.tenant.CreateTenantUserCommand;
import com.ld.dms.tenant.application.tenant.TenantUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 结算提现审批、并发锁、两阶段打款三态、PII 审计与 ShedLock 跨租户查单真实 MySQL + Redis 集成测试（对应设计文档 011）。
 * 由 {@code make verify-integration} 触发（依赖 {@code make demo-up} 拉起的本地容器）。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dms.order.settlement-scan-delay-ms=3600000",
                "dms.order.settlement-scan-initial-delay-ms=3600000",
                "dms.settlement.payout-query-delay-ms=3600000",
                "dms.settlement.payout-query-initial-delay-ms=3600000"
        })
class SettlementPayoutMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "InitPass1";

    @MockitoBean
    private PayoutChannelPort payoutChannelPort;

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private TenantUserService tenantUserService;

    @Autowired
    private SettlementLedgerService settlementLedgerService;

    @Autowired
    private PayoutQueryScheduler payoutQueryScheduler;

    @Autowired
    private RedissonClient redissonClient;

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
        }
        jdbcTemplate.update("DELETE FROM shedlock WHERE name = ?", "dms:settlement:payout-query-scan");
        createdTenantIds.clear();
        tenantCodes.clear();
    }

    @Test
    void scenario1ManualApproveRetryAndFundsConservation() {
        TenantFixture tenant = createTenant("SP1", 1000L, 100, 0L);
        DistributorFixture dist = createDistributor(tenant.tenantId());
        seedBalance(tenant.tenantId(), dist.id(), 10000L);
        String tenantToken = tenantLogin(tenant.tenantCode(), tenant.adminUsername());
        String distributorToken = distributorLogin(tenant.tenantCode(), dist.mobile());

        when(payoutChannelPort.submitPayout(any()))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.FAILED, null, "BANK_REJECT", "银行退回"))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.SUCCESS, "BANK-TRADE-0001", null, null));

        Map<String, Object> bankPayee = bankPayee();
        JsonNode applied = applyWithdrawal(distributorToken, 5000L, "BANK", bankPayee);
        long withdrawalId = applied.path("withdrawalId").asLong();
        assertThat(applied.path("withdrawalStatus").asText()).isEqualTo("PENDING_REVIEW");
        assertThat(applied.path("feeAmount").asLong()).isEqualTo(50L);
        assertThat(applied.path("actualAmount").asLong()).isEqualTo(4950L);

        JsonNode account = getData(distributorToken, "/api/distributor/v1/settlement/account");
        assertThat(account.path("withdrawableAmount").asLong()).isEqualTo(5000L);
        assertThat(account.path("pendingWithdrawAmount").asLong()).isEqualTo(5000L);
        assertAccount(tenant.tenantId(), dist.id(), 0L, 5000L, 5000L, 0L);

        ResponseEntity<String> secondApply = postJson(distributorToken,
                "/api/distributor/v1/settlement/withdrawals", withdrawalBody(5000L, "BANK", bankPayee));
        assertError(secondApply, HttpStatus.UNPROCESSABLE_ENTITY, 42213);

        JsonNode approved = parseData(postJson(tenantToken,
                "/api/tenant/v1/settlement/withdrawals/" + withdrawalId + "/approve", null));
        assertThat(approved.path("withdrawalStatus").asText()).isEqualTo("PAY_FAILED");
        assertThat(approved.path("payoutStatus").asText()).isEqualTo("PAY_FAILED");
        assertThat(approved.path("attemptNo").asInt()).isEqualTo(1);
        assertThat(approved.path("failCode").asText()).isEqualTo("BANK_REJECT");
        // FAILED 时在途余额严格保持冻结不退回
        assertAccount(tenant.tenantId(), dist.id(), 0L, 5000L, 5000L, 0L);

        JsonNode retried = parseData(postJson(tenantToken,
                "/api/tenant/v1/settlement/withdrawals/" + withdrawalId + "/retry-payout", null));
        assertThat(retried.path("attemptNo").asInt()).isEqualTo(2);
        assertThat(retried.path("payoutStatus").asText()).isEqualTo("PAID");
        assertThat(retried.path("withdrawalStatus").asText()).isEqualTo("PAID");
        assertThat(retried.path("channelTradeNo").asText()).isEqualTo("BANK-TRADE-0001");
        assertAccount(tenant.tenantId(), dist.id(), 0L, 5000L, 0L, 0L);

        List<Map<String, Object>> attempts = jdbcTemplate.queryForList(
                "SELECT attempt_no, status, amount FROM stl_payout_order "
                        + "WHERE tenant_id = ? AND withdrawal_id = ? ORDER BY attempt_no",
                tenant.tenantId(), withdrawalId);
        assertThat(attempts).hasSize(2);
        assertThat(intVal(attempts.get(0).get("attempt_no"))).isEqualTo(1);
        assertThat(attempts.get(0).get("status")).isEqualTo("PAY_FAILED");
        assertThat(longVal(attempts.get(0).get("amount"))).isEqualTo(4950L);
        assertThat(intVal(attempts.get(1).get("attempt_no"))).isEqualTo(2);
        assertThat(attempts.get(1).get("status")).isEqualTo("PAID");
        assertThat(longVal(attempts.get(1).get("amount"))).isEqualTo(4950L);

        Integer successEntries = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_ledger_entry WHERE tenant_id = ? AND distributor_id = ? "
                        + "AND biz_type = 'WITHDRAW_SUCCESS' AND bucket = 'PENDING_WITHDRAW' AND delta_amount = -5000",
                Integer.class, tenant.tenantId(), dist.id());
        assertThat(successEntries).isEqualTo(1);
        assertBucketConservation(tenant.tenantId(), dist.id());
    }

    @Test
    void scenario2AutoApproveRejectTerminateAndPiiProtection() {
        TenantFixture tenant = createTenant("SP2", 1000L, 100, 2000L);
        DistributorFixture dist = createDistributor(tenant.tenantId());
        seedBalance(tenant.tenantId(), dist.id(), 10000L);
        String tenantAdminToken = tenantLogin(tenant.tenantCode(), tenant.adminUsername());
        String financeUsername = "fin_" + tenant.tenantId();
        String operatorUsername = "ops_" + tenant.tenantId();
        createTenantUser(tenant.tenantId(), financeUsername, "FINANCE");
        createTenantUser(tenant.tenantId(), operatorUsername, "OPERATOR");
        String financeToken = tenantLogin(tenant.tenantCode(), financeUsername);
        String operatorToken = tenantLogin(tenant.tenantCode(), operatorUsername);
        String distributorToken = distributorLogin(tenant.tenantCode(), dist.mobile());

        when(payoutChannelPort.submitPayout(any()))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.SUCCESS, "ALIPAY-TRADE-0001", null, null))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.FAILED, null, "ALIPAY_REJECT", "支付宝退回"));

        Map<String, Object> alipayPayee = Map.of("account", "alice@example.com", "realName", "李四");

        // 自动免审：1500 <= 2000，事务外完成打款至 PAID
        JsonNode auto = applyWithdrawal(distributorToken, 1500L, "ALIPAY", alipayPayee);
        long autoId = auto.path("withdrawalId").asLong();
        assertThat(auto.path("withdrawalStatus").asText()).isEqualTo("PAID");
        assertThat(auto.path("payoutStatus").asText()).isEqualTo("PAID");
        assertThat(auto.path("feeAmount").asLong()).isEqualTo(15L);
        assertThat(auto.path("actualAmount").asLong()).isEqualTo(1485L);
        assertAccount(tenant.tenantId(), dist.id(), 0L, 8500L, 0L, 0L);
        Map<String, Object> autoRow = jdbcTemplate.queryForMap(
                "SELECT status FROM stl_withdrawal_request WHERE tenant_id = ? AND id = ?", tenant.tenantId(), autoId);
        assertThat(autoRow.get("status")).isEqualTo("PAID");

        // PII 加密落库
        Map<String, Object> payeeRow = jdbcTemplate.queryForMap(
                "SELECT payee_info_encrypted, payee_info_masked FROM stl_withdrawal_request WHERE tenant_id = ? AND id = ?",
                tenant.tenantId(), autoId);
        String encrypted = String.valueOf(payeeRow.get("payee_info_encrypted"));
        assertThat(encrypted).startsWith("v1:").doesNotContain("alice@example.com").doesNotContain("李四");
        assertThat(payeeRow.get("payee_info_masked")).isEqualTo("a***@example.com (*四)");

        // 常规列表/详情仅返回脱敏
        ResponseEntity<String> detailResp = getWithToken(distributorToken,
                "/api/distributor/v1/settlement/withdrawals/" + autoId);
        assertThat(detailResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detailResp.getBody()).doesNotContain("alice@example.com").doesNotContain("李四")
                .doesNotContain(encrypted);
        JsonNode detail = parseData(detailResp);
        assertThat(detail.path("withdrawal").path("payeeInfoMasked").asText()).isEqualTo("a***@example.com (*四)");
        assertThat(detail.path("withdrawal").has("payeeInfoEncrypted")).isFalse();

        ResponseEntity<String> tenantListResp = getWithToken(tenantAdminToken,
                "/api/tenant/v1/settlement/withdrawals?distributorId=" + dist.id());
        assertThat(tenantListResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tenantListResp.getBody()).doesNotContain("alice@example.com").doesNotContain("李四")
                .doesNotContain(encrypted);
        assertThat(parseData(tenantListResp).path("items").get(0).path("payeeInfoMasked").asText())
                .isEqualTo("a***@example.com (*四)");

        // 具备 PII_DECRYPT 的财务可看明文
        JsonNode plain = parseData(getWithToken(financeToken,
                "/api/tenant/v1/settlement/withdrawals/" + autoId + "/payee-plaintext"));
        assertThat(plain.path("payeeInfo").path("account").asText()).isEqualTo("alice@example.com");
        assertThat(plain.path("payeeInfo").path("realName").asText()).isEqualTo("李四");
        // 无 PII_DECRYPT 的运营账号被拒绝 403
        ResponseEntity<String> forbidden = getWithToken(operatorToken,
                "/api/tenant/v1/settlement/withdrawals/" + autoId + "/payee-plaintext");
        assertError(forbidden, HttpStatus.FORBIDDEN, 40300);

        // 超免审上限 -> PENDING_REVIEW -> 驳回退回
        JsonNode pending = applyWithdrawal(distributorToken, 3000L, "ALIPAY", alipayPayee);
        long rejectId = pending.path("withdrawalId").asLong();
        assertThat(pending.path("withdrawalStatus").asText()).isEqualTo("PENDING_REVIEW");
        assertThat(pending.path("feeAmount").asLong()).isEqualTo(30L);
        assertAccount(tenant.tenantId(), dist.id(), 0L, 5500L, 3000L, 0L);

        JsonNode rejected = parseData(postJson(financeToken,
                "/api/tenant/v1/settlement/withdrawals/" + rejectId + "/reject",
                json(Map.of("reason", "凭证不符"))));
        assertThat(rejected.path("status").asText()).isEqualTo("REJECTED");
        assertAccount(tenant.tenantId(), dist.id(), 0L, 8500L, 0L, 0L);

        String rejectNo = jdbcTemplate.queryForObject(
                "SELECT withdraw_no FROM stl_withdrawal_request WHERE tenant_id = ? AND id = ?",
                String.class, tenant.tenantId(), rejectId);
        Map<String, Long> refundDeltas = ledgerDeltasByBucket(tenant.tenantId(), "WITHDRAW_REFUND", rejectNo);
        assertThat(refundDeltas).containsEntry("PENDING_WITHDRAW", -3000L).containsEntry("WITHDRAWABLE", 3000L)
                .hasSize(2);

        // 再发起 3000 -> 通道 FAILED -> 终止退回
        JsonNode pendingAgain = applyWithdrawal(distributorToken, 3000L, "ALIPAY", alipayPayee);
        long terminateId = pendingAgain.path("withdrawalId").asLong();
        assertThat(pendingAgain.path("withdrawalStatus").asText()).isEqualTo("PENDING_REVIEW");
        JsonNode failed = parseData(postJson(financeToken,
                "/api/tenant/v1/settlement/withdrawals/" + terminateId + "/approve", null));
        assertThat(failed.path("withdrawalStatus").asText()).isEqualTo("PAY_FAILED");
        assertThat(failed.path("payoutStatus").asText()).isEqualTo("PAY_FAILED");
        assertAccount(tenant.tenantId(), dist.id(), 0L, 5500L, 3000L, 0L);

        JsonNode terminated = parseData(postJson(financeToken,
                "/api/tenant/v1/settlement/withdrawals/" + terminateId + "/terminate",
                json(Map.of("reason", "渠道退回"))));
        assertThat(terminated.path("status").asText()).isEqualTo("TERMINATED");
        assertAccount(tenant.tenantId(), dist.id(), 0L, 8500L, 0L, 0L);
        assertBucketConservation(tenant.tenantId(), dist.id());
    }

    @Test
    void scenario3TimeoutUnknownStalledInitAndSchedulerCrossTenant() {
        TenantFixture tenantA = createTenant("SP3A", 100L, 0, 5000L);
        TenantFixture tenantB = createTenant("SP3B", 100L, 0, 5000L);
        DistributorFixture distA = createDistributor(tenantA.tenantId());
        DistributorFixture distB = createDistributor(tenantB.tenantId());
        seedBalance(tenantA.tenantId(), distA.id(), 2000L);
        seedBalance(tenantB.tenantId(), distB.id(), 2000L);
        String distributorTokenA = distributorLogin(tenantA.tenantCode(), distA.mobile());
        String distributorTokenB = distributorLogin(tenantB.tenantCode(), distB.mobile());
        Map<String, Object> alipayPayee = Map.of("account", "carol@example.com", "realName", "赵六");

        when(payoutChannelPort.submitPayout(any()))
                .thenReturn(new PayoutSubmitResult(PayoutChannelOutcome.UNKNOWN, null, "CHANNEL_TIMEOUT", "通道超时"));

        // 租户 A：UNKNOWN -> 打款单 PAYING 且 next_query_at 非空
        JsonNode appliedA = applyWithdrawal(distributorTokenA, 1000L, "ALIPAY", alipayPayee);
        long withdrawalAId = appliedA.path("withdrawalId").asLong();
        assertThat(appliedA.path("withdrawalStatus").asText()).isEqualTo("PAYING");
        assertThat(appliedA.path("payoutStatus").asText()).isEqualTo("PAYING");
        long payoutAId = jdbcTemplate.queryForObject(
                "SELECT id FROM stl_payout_order WHERE tenant_id = ? AND withdrawal_id = ?",
                Long.class, tenantA.tenantId(), withdrawalAId);
        Map<String, Object> payoutA = jdbcTemplate.queryForMap(
                "SELECT payout_no, status, next_query_at FROM stl_payout_order WHERE id = ?", payoutAId);
        assertThat(payoutA.get("status")).isEqualTo("PAYING");
        assertThat(payoutA.get("next_query_at")).isNotNull();
        assertThat(toLocalDateTime(payoutA.get("next_query_at"))).isAfter(LocalDateTime.now());
        JsonNode detailA = getData(distributorTokenA,
                "/api/distributor/v1/settlement/withdrawals/" + withdrawalAId);
        assertThat(detailA.path("payoutAttempts").get(0).path("nextQueryAt").asText()).isNotBlank();

        // 租户 B：模拟阶段 1 写入 INIT 后进程崩溃，滞留 5 分钟
        JsonNode appliedB = applyWithdrawal(distributorTokenB, 1000L, "ALIPAY", alipayPayee);
        long withdrawalBId = appliedB.path("withdrawalId").asLong();
        long payoutBId = jdbcTemplate.queryForObject(
                "SELECT id FROM stl_payout_order WHERE tenant_id = ? AND withdrawal_id = ?",
                Long.class, tenantB.tenantId(), withdrawalBId);
        jdbcTemplate.update(
                "UPDATE stl_payout_order SET status = 'INIT', next_query_at = NULL, created_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(5), payoutBId);

        // 回拨租户 A 打款单 next_query_at 至过去，触发到期查单
        jdbcTemplate.update("UPDATE stl_payout_order SET next_query_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(1), payoutAId);

        when(payoutChannelPort.queryPayout(anyLong(), anyString(), any(PayoutChannel.class)))
                .thenReturn(new PayoutQueryResult(PayoutChannelOutcome.SUCCESS, "QUERY-TRADE-OK", null, null));
        jdbcTemplate.update("DELETE FROM shedlock WHERE name = ?", "dms:settlement:payout-query-scan");
        TenantContext.clear();

        Integer processed = payoutQueryScheduler.scanAndReconcileDuePayouts();

        assertThat(processed).isGreaterThanOrEqualTo(2);
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM stl_payout_order WHERE id = ?", String.class, payoutAId)).isEqualTo("PAID");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM stl_payout_order WHERE id = ?", String.class, payoutBId)).isEqualTo("PAID");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM stl_withdrawal_request WHERE tenant_id = ? AND id = ?",
                String.class, tenantA.tenantId(), withdrawalAId)).isEqualTo("PAID");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM stl_withdrawal_request WHERE tenant_id = ? AND id = ?",
                String.class, tenantB.tenantId(), withdrawalBId)).isEqualTo("PAID");
        assertAccount(tenantA.tenantId(), distA.id(), 0L, 1000L, 0L, 0L);
        assertAccount(tenantB.tenantId(), distB.id(), 0L, 1000L, 0L, 0L);
        assertBucketConservation(tenantA.tenantId(), distA.id());
        assertBucketConservation(tenantB.tenantId(), distB.id());
    }

    @Test
    void scenario4RedissonAccountLockConcurrentConflictReturns409() throws Exception {
        TenantFixture tenant = createTenant("SP4", 1000L, 0, 0L);
        DistributorFixture dist = createDistributor(tenant.tenantId());
        seedBalance(tenant.tenantId(), dist.id(), 5000L);
        String distributorToken = distributorLogin(tenant.tenantCode(), dist.mobile());
        Map<String, Object> bankPayee = bankPayee();
        String lockKey = "dms:settlement:acct-lock:" + tenant.tenantId() + ":" + dist.id();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = executor.submit(() -> {
            RLock lock = redissonClient.getLock(lockKey);
            lock.lock();
            try {
                locked.countDown();
                release.await(15, TimeUnit.SECONDS);
            } finally {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
            return null;
        });
        try {
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            ResponseEntity<String> conflict = postJson(distributorToken,
                    "/api/distributor/v1/settlement/withdrawals", withdrawalBody(1000L, "BANK", bankPayee));
            assertError(conflict, HttpStatus.CONFLICT, 40900);
            assertAccount(tenant.tenantId(), dist.id(), 0L, 5000L, 0L, 0L);
        } finally {
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
            executor.shutdownNow();
        }

        JsonNode afterRelease = applyWithdrawal(distributorToken, 1000L, "BANK", bankPayee);
        assertThat(afterRelease.path("withdrawalStatus").asText()).isEqualTo("PENDING_REVIEW");
        assertAccount(tenant.tenantId(), dist.id(), 0L, 4000L, 1000L, 0L);
        assertBucketConservation(tenant.tenantId(), dist.id());
    }

    private TenantFixture createTenant(String prefix, long minAmount, int feeBps, long autoApproveLimit) {
        String suffix = uniqueSuffix();
        String code = prefix + "_" + suffix;
        String adminUsername = "adm_" + suffix.toLowerCase(Locale.ROOT);
        TenantSettingSnapshot setting = new TenantSettingSnapshot(
                0L, false, false, 7, 2, minAmount, feeBps, autoApproveLimit);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                code, "结算集成测试-" + code, null, null, adminUsername, PASSWORD, null, setting),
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
        return new DistributorFixture(view.id(), mobile);
    }

    private void createTenantUser(long tenantId, String username, String roleCode) {
        Long roleId = jdbcTemplate.queryForObject(
                "SELECT id FROM tnt_role WHERE tenant_id = ? AND role_code = ?",
                Long.class, tenantId, roleCode);
        inTenant(tenantId, () -> tenantUserService.createUser(
                new CreateTenantUserCommand(username, PASSWORD, null, List.of(roleId)), OPERATOR_ID, CLIENT_IP));
    }

    private void seedBalance(long tenantId, long distributorId, long amount) {
        String key = "SEED-" + uniqueSuffix();
        inTenant(tenantId, () -> {
            settlementLedgerService.freezeCommission(tenantId, distributorId, key + "-FREEZE", key, amount);
            settlementLedgerService.settleCommission(tenantId, distributorId, key + "-SETTLE", key, amount);
            return null;
        });
    }

    private String tenantLogin(String tenantCode, String username) {
        ResponseEntity<String> resp = postJson(null, "/api/tenant/v1/auth/login", json(Map.of(
                "tenantCode", tenantCode, "username", username, "password", PASSWORD)));
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        return parseData(resp).path("token").asText();
    }

    private String distributorLogin(String tenantCode, String mobile) {
        ResponseEntity<String> resp = postJson(null, "/api/distributor/v1/auth/login", json(Map.of(
                "tenantCode", tenantCode, "mobile", mobile, "password", PASSWORD)));
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        return parseData(resp).path("token").asText();
    }

    private JsonNode applyWithdrawal(String distributorToken, long amount, String channel,
                                     Map<String, Object> payeeInfo) {
        ResponseEntity<String> resp = postJson(distributorToken, "/api/distributor/v1/settlement/withdrawals",
                withdrawalBody(amount, channel, payeeInfo));
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        return parseData(resp);
    }

    private String withdrawalBody(long amount, String channel, Map<String, Object> payeeInfo) {
        return json(Map.of("applyAmount", amount, "payoutChannel", channel, "payeeInfo", payeeInfo));
    }

    private ResponseEntity<String> postJson(String token, String path, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return restTemplate.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> getWithToken(String token, String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private JsonNode getData(String token, String path) {
        ResponseEntity<String> resp = getWithToken(token, path);
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(HttpStatus.OK);
        return parseData(resp);
    }

    private JsonNode parseData(ResponseEntity<String> resp) {
        JsonNode root = readJson(resp.getBody());
        assertThat(root.path("code").asInt()).as(resp.getBody()).isZero();
        return root.path("data");
    }

    private void assertError(ResponseEntity<String> resp, HttpStatus expectedStatus, int expectedCode) {
        assertThat(resp.getStatusCode()).as(resp.getBody()).isEqualTo(expectedStatus);
        assertThat(readJson(resp.getBody()).path("code").asInt()).isEqualTo(expectedCode);
    }

    private void assertAccount(long tenantId, long distributorId,
                               long frozen, long withdrawable, long pending, long arrears) {
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT frozen_amount, withdrawable_amount, pending_withdraw_amount, arrears_amount "
                        + "FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                tenantId, distributorId);
        assertThat(longVal(row.get("frozen_amount"))).isEqualTo(frozen);
        assertThat(longVal(row.get("withdrawable_amount"))).isEqualTo(withdrawable);
        assertThat(longVal(row.get("pending_withdraw_amount"))).isEqualTo(pending);
        assertThat(longVal(row.get("arrears_amount"))).isEqualTo(arrears);
    }

    private void assertBucketConservation(long tenantId, long distributorId) {
        Map<String, Object> account = jdbcTemplate.queryForMap(
                "SELECT frozen_amount, withdrawable_amount, pending_withdraw_amount, arrears_amount "
                        + "FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                tenantId, distributorId);
        Map<String, Long> sums = new HashMap<>();
        for (Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT bucket, SUM(delta_amount) AS total FROM stl_ledger_entry "
                        + "WHERE tenant_id = ? AND distributor_id = ? GROUP BY bucket",
                tenantId, distributorId)) {
            sums.put(String.valueOf(row.get("bucket")), longVal(row.get("total")));
        }
        assertThat(sums.getOrDefault("FROZEN", 0L)).isEqualTo(longVal(account.get("frozen_amount")));
        assertThat(sums.getOrDefault("WITHDRAWABLE", 0L)).isEqualTo(longVal(account.get("withdrawable_amount")));
        assertThat(sums.getOrDefault("PENDING_WITHDRAW", 0L))
                .isEqualTo(longVal(account.get("pending_withdraw_amount")));
        assertThat(sums.getOrDefault("ARREARS", 0L)).isEqualTo(longVal(account.get("arrears_amount")));
        Integer brokenRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_ledger_entry WHERE tenant_id = ? AND distributor_id = ? "
                        + "AND balance_before + delta_amount <> balance_after",
                Integer.class, tenantId, distributorId);
        assertThat(brokenRows).isZero();
    }

    private Map<String, Long> ledgerDeltasByBucket(long tenantId, String bizType, String bizNo) {
        Map<String, Long> deltas = new HashMap<>();
        for (Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT bucket, delta_amount FROM stl_ledger_entry "
                        + "WHERE tenant_id = ? AND biz_type = ? AND biz_no = ?",
                tenantId, bizType, bizNo)) {
            deltas.put(String.valueOf(row.get("bucket")), longVal(row.get("delta_amount")));
        }
        return deltas;
    }

    private static Map<String, Object> bankPayee() {
        return Map.of("bankName", "招商银行", "cardNo", "6225880012345678", "accountName", "王五");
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

    private static int intVal(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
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

    private static String uniqueSuffix() {
        String raw = Long.toString(System.nanoTime(), 36).toUpperCase(Locale.ROOT);
        return raw.length() > 10 ? raw.substring(raw.length() - 10) : raw;
    }

    private record TenantFixture(long tenantId, String tenantCode, String adminUsername) {
    }

    private record DistributorFixture(long id, String mobile) {
    }
}
