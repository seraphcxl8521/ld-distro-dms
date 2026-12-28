package com.ld.dms.app.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorTerminationGuard;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.settlement.application.clearance.ManualClearanceResult;
import com.ld.dms.settlement.application.clearance.ManualClearanceService;
import com.ld.dms.settlement.application.ledger.LedgerBucketDelta;
import com.ld.dms.settlement.application.ledger.LedgerMutationResult;
import com.ld.dms.settlement.application.ledger.SettlementLedgerService;
import com.ld.dms.settlement.application.withdrawal.ApplyWithdrawalCommand;
import com.ld.dms.settlement.application.withdrawal.WithdrawalOperationResult;
import com.ld.dms.settlement.application.withdrawal.WithdrawalRequestService;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalStatus;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 结算模块真实 MySQL 8.0 + Redis 端到端集成测试（账本守恒、欠款抵扣、人工核销、清退守卫、多租户 HTTP 隔离与只读无副作用）。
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
class SettlementLedgerMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "InitPass1";

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private SettlementLedgerService settlementLedgerService;

    @Autowired
    private ManualClearanceService manualClearanceService;

    @Autowired
    private WithdrawalRequestService withdrawalRequestService;

    @Autowired
    private DistributorTerminationGuard distributorTerminationGuard;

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
    private final Map<Long, Long> tierIdsByTenant = new HashMap<>();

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
        createdTenantIds.clear();
        tenantCodes.clear();
        tenantAdminUsernames.clear();
        tierIdsByTenant.clear();
    }

    @Test
    void scenario1FourBucketConservationArrearsOffsetAndIdempotency() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("S1_" + suffix, 0L, 0, 0L);
        DistributorDetailView dist = createDist(tenantId, "1381000" + uniqueDigits4());
        long distId = dist.id();

        // 正向 freezeCommission(10000)
        LedgerMutationResult first = settlementLedgerService.freezeCommission(
                tenantId, distId, "S1-FREEZE-" + suffix, "BIZ1-" + suffix, 10000L);
        assertThat(first.duplicate()).isFalse();
        assertThat(first.accountSnapshot().frozenAmount()).isEqualTo(10000L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT frozen_amount FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                Long.class, tenantId, distId)).isEqualTo(10000L);
        assertThat(countLedger(tenantId, distId, "COMM_FREEZE")).isEqualTo(1);

        // 重复同一 bizKey 幂等忽略
        LedgerMutationResult duplicate = settlementLedgerService.freezeCommission(
                tenantId, distId, "S1-FREEZE-" + suffix, "BIZ1-" + suffix, 10000L);
        assertThat(duplicate.duplicate()).isTrue();
        assertThat(duplicate.entries()).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT frozen_amount FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                Long.class, tenantId, distId)).isEqualTo(10000L);
        assertThat(countLedgerRows(tenantId, distId)).isEqualTo(1);

        // settleCommission(10000) -> withdrawable=10000
        LedgerMutationResult settled = settlementLedgerService.settleCommission(
                tenantId, distId, "S1-SETTLE-" + suffix, "BIZ2-" + suffix, 10000L);
        assertThat(settled.accountSnapshot().frozenAmount()).isZero();
        assertThat(settled.accountSnapshot().withdrawableAmount()).isEqualTo(10000L);

        // 另有一笔 freezeCommission(5000) 冻结余额
        settlementLedgerService.freezeCommission(
                tenantId, distId, "S1-FREEZE2-" + suffix, "BIZ3-" + suffix, 5000L);

        // 已结算逆向冲正 13000：仅扣可提现 10000，余 3000 转欠款；冻结 5000 不得被跨桶挪用
        LedgerMutationResult reversed = settlementLedgerService.reverseSettledCommission(
                tenantId, distId, "S1-REVERSE-" + suffix, "BIZ4-" + suffix, 13000L);
        assertThat(reversed.accountSnapshot().withdrawableAmount()).isZero();
        assertThat(reversed.accountSnapshot().arrearsAmount()).isEqualTo(3000L);
        assertThat(reversed.accountSnapshot().frozenAmount()).isEqualTo(5000L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT frozen_amount FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                Long.class, tenantId, distId)).isEqualTo(5000L);

        // 对冻结执行 settleCommission(5000)：优先抵扣 3000 欠款，剩余 2000 入可提现
        LedgerMutationResult offset = settlementLedgerService.settleCommission(
                tenantId, distId, "S1-SETTLE2-" + suffix, "BIZ5-" + suffix, 5000L);
        assertThat(offset.duplicate()).isFalse();
        assertThat(offset.accountSnapshot().frozenAmount()).isZero();
        assertThat(offset.accountSnapshot().arrearsAmount()).isZero();
        assertThat(offset.accountSnapshot().withdrawableAmount()).isEqualTo(2000L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT SUM(delta_amount) FROM stl_ledger_entry "
                        + "WHERE tenant_id = ? AND distributor_id = ? AND biz_type = ? AND bucket = ?",
                Long.class, tenantId, distId, "ARREARS_OFFSET", "ARREARS")).isEqualTo(-3000L);

        // 四桶流水守恒：按 bucket 分组 SUM(delta_amount) 严格等于 stl_account 四列
        Map<String, Long> bucketSums = new HashMap<>();
        jdbcTemplate.queryForList(
                        "SELECT bucket, SUM(delta_amount) AS total FROM stl_ledger_entry "
                                + "WHERE tenant_id = ? AND distributor_id = ? GROUP BY bucket",
                        tenantId, distId)
                .forEach(row -> bucketSums.put(String.valueOf(row.get("bucket")),
                        ((Number) row.get("total")).longValue()));
        Map<String, Object> accountRow = jdbcTemplate.queryForMap(
                "SELECT frozen_amount, withdrawable_amount, pending_withdraw_amount, arrears_amount "
                        + "FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                tenantId, distId);
        assertThat(bucketSums.getOrDefault("FROZEN", 0L)).isEqualTo(longVal(accountRow.get("frozen_amount")));
        assertThat(bucketSums.getOrDefault("WITHDRAWABLE", 0L))
                .isEqualTo(longVal(accountRow.get("withdrawable_amount")));
        assertThat(bucketSums.getOrDefault("PENDING_WITHDRAW", 0L))
                .isEqualTo(longVal(accountRow.get("pending_withdraw_amount")));
        assertThat(bucketSums.getOrDefault("ARREARS", 0L)).isEqualTo(longVal(accountRow.get("arrears_amount")));
        assertThat(longVal(accountRow.get("frozen_amount"))).isZero();
        assertThat(longVal(accountRow.get("withdrawable_amount"))).isEqualTo(2000L);
        assertThat(longVal(accountRow.get("arrears_amount"))).isZero();

        // 每条流水 balance_before + delta_amount == balance_after，共 9 条原子流水
        List<Map<String, Object>> entries = jdbcTemplate.queryForList(
                "SELECT bucket, delta_amount, balance_before, balance_after FROM stl_ledger_entry "
                        + "WHERE tenant_id = ? AND distributor_id = ?",
                tenantId, distId);
        assertThat(entries).hasSize(9);
        for (Map<String, Object> entry : entries) {
            assertThat(longVal(entry.get("balance_before")) + longVal(entry.get("delta_amount")))
                    .isEqualTo(longVal(entry.get("balance_after")));
        }
    }

    @Test
    void scenario2ManualClearanceAndTerminationGuardBlocksPendingWithdraw() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("S2_" + suffix, 0L, 0, 0L);
        DistributorDetailView dist = createDist(tenantId, "1382000" + uniqueDigits4());
        long distId = dist.id();

        // 造出 frozen=1000, withdrawable=2000, arrears=500
        settlementLedgerService.applyDeltas(tenantId, distId, "S2-SETUP-" + suffix, "S2-BIZ-" + suffix, List.of(
                new LedgerBucketDelta(SettlementBucket.FROZEN, LedgerBizType.COMM_FREEZE, 1000L),
                new LedgerBucketDelta(SettlementBucket.WITHDRAWABLE, LedgerBizType.COMM_SETTLE, 2000L),
                new LedgerBucketDelta(SettlementBucket.ARREARS, LedgerBizType.REV_TO_ARREARS, 500L)));

        // 未确认核销调用清退守卫 -> 409 CONFLICT
        assertThatThrownBy(() -> inTenant(tenantId, () -> {
            distributorTerminationGuard.checkCanTerminate(tenantId, distId, false);
            return null;
        })).isInstanceOfSatisfying(BusinessException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));

        // 人工核销：三桶全部归零，生成 3 条 MANUAL_CLEARANCE 流水
        ManualClearanceResult cleared = manualClearanceService.clearAccount(tenantId, distId, OPERATOR_ID, "清退核销");
        assertThat(cleared.clearedFrozenAmount()).isEqualTo(1000L);
        assertThat(cleared.clearedWithdrawableAmount()).isEqualTo(2000L);
        assertThat(cleared.clearedArrearsAmount()).isEqualTo(500L);
        assertThat(cleared.accountSnapshot().frozenAmount()).isZero();
        assertThat(cleared.accountSnapshot().withdrawableAmount()).isZero();
        assertThat(cleared.accountSnapshot().arrearsAmount()).isZero();

        List<Map<String, Object>> clearanceEntries = jdbcTemplate.queryForList(
                "SELECT bucket, delta_amount, balance_before, balance_after FROM stl_ledger_entry "
                        + "WHERE tenant_id = ? AND distributor_id = ? AND biz_type = ?",
                tenantId, distId, "MANUAL_CLEARANCE");
        assertThat(clearanceEntries).hasSize(3);
        assertThat(clearanceEntries).allSatisfy(row -> {
            long before = longVal(row.get("balance_before"));
            long delta = longVal(row.get("delta_amount"));
            assertThat(before + delta).isEqualTo(longVal(row.get("balance_after")));
            assertThat(longVal(row.get("balance_after"))).isZero();
        });
        assertThat(clearanceEntries).extracting(row -> longVal(row.get("delta_amount")))
                .containsExactlyInAnyOrder(-1000L, -2000L, -500L);

        // 分桶求和与账户四列一致（此时均为 0）
        List<Map<String, Object>> bucketSums = jdbcTemplate.queryForList(
                "SELECT bucket, SUM(delta_amount) AS total FROM stl_ledger_entry "
                        + "WHERE tenant_id = ? AND distributor_id = ? GROUP BY bucket",
                tenantId, distId);
        assertThat(bucketSums).isNotEmpty();
        for (Map<String, Object> row : bucketSums) {
            assertThat(longVal(row.get("total"))).isZero();
        }

        // 核销后守卫通过
        assertThatCode(() -> inTenant(tenantId, () -> {
            distributorTerminationGuard.checkCanTerminate(tenantId, distId, false);
            return null;
        })).doesNotThrowAnyException();

        // 另一分销商存在在途提现（pending_withdraw_amount > 0）
        DistributorDetailView pendingDist = createDist(tenantId, "1382001" + uniqueDigits4());
        long pendingDistId = pendingDist.id();
        settlementLedgerService.applyDeltas(tenantId, pendingDistId, "S2-WDR-" + suffix, "S2-WDR-BIZ-" + suffix,
                List.of(new LedgerBucketDelta(SettlementBucket.WITHDRAWABLE, LedgerBizType.COMM_SETTLE, 2000L)));
        WithdrawalOperationResult withdrawal = withdrawalRequestService.applyWithdrawal(new ApplyWithdrawalCommand(
                tenantId, pendingDistId, 1000L, PayoutChannel.WECHAT,
                new PayeeInfo("openid-" + suffix, null, null, null, "张三", null)));
        assertThat(withdrawal.status()).isEqualTo(WithdrawalStatus.PENDING_REVIEW);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT pending_withdraw_amount FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                Long.class, tenantId, pendingDistId)).isEqualTo(1000L);

        // 人工核销被 42216 拦截
        assertThatThrownBy(() -> manualClearanceService.clearAccount(
                tenantId, pendingDistId, OPERATOR_ID, "尝试核销"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED));

        // 清退守卫：即使勾选强制核销也强制抛出 42216
        assertThatThrownBy(() -> inTenant(tenantId, () -> {
            distributorTerminationGuard.checkCanTerminate(tenantId, pendingDistId, true);
            return null;
        })).isInstanceOfSatisfying(BusinessException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED));
        assertThatThrownBy(() -> inTenant(tenantId, () -> {
            distributorTerminationGuard.checkCanTerminate(tenantId, pendingDistId, false);
            return null;
        })).isInstanceOfSatisfying(BusinessException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED));
    }

    @Test
    void scenario3AccountFreezeIsolationAndMultiTenantHttpIsolation() throws Exception {
        String suffix = uniqueSuffix();
        long tenantA = createTenant("S3A_" + suffix, 0L, 0, 0L);
        long tenantB = createTenant("S3B_" + suffix, 0L, 0, 0L);
        String codeA = tenantCodes.get(tenantA);
        String codeB = tenantCodes.get(tenantB);
        String mobileA = "1383000" + uniqueDigits4();
        DistributorDetailView distA = createDist(tenantA, mobileA);
        DistributorDetailView distB = createDist(tenantB, "1383001" + uniqueDigits4());
        long distAId = distA.id();
        long distBId = distB.id();

        // 租户 B 造账户与流水（用于验证跨租户不可见）
        settlementLedgerService.applyDeltas(tenantB, distBId, "S3-B-" + suffix, "S3-B-BIZ-" + suffix,
                List.of(new LedgerBucketDelta(SettlementBucket.WITHDRAWABLE, LedgerBizType.COMM_SETTLE, 3000L)));

        // 租户 A 给分销商 A 造可提现余额
        settlementLedgerService.applyDeltas(tenantA, distAId, "S3-A-" + suffix, "S3-A-BIZ-" + suffix,
                List.of(new LedgerBucketDelta(SettlementBucket.WITHDRAWABLE, LedgerBizType.COMM_SETTLE, 5000L)));

        String tenantAToken = loginTenant(codeA, tenantAdminUsernames.get(tenantA));
        String tenantBToken = loginTenant(codeB, tenantAdminUsernames.get(tenantB));
        String distAToken = loginDistributor(codeA, mobileA);

        // 租户 A 止付分销商 A
        ResponseEntity<String> freezeResp = httpPost(
                "/api/tenant/v1/settlement/accounts/" + distAId + "/freeze", tenantAToken,
                "{\"reason\":\"风控止付\"}", Map.of());
        assertThat(freezeResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readJson(freezeResp.getBody()).path("data").path("status").asText()).isEqualTo("FROZEN");

        // 分销商 A 发起提现被 42210 拦截（账户止付冻结）
        String withdrawalBody = "{\"applyAmount\":1000,\"payoutChannel\":\"WECHAT\","
                + "\"payeeInfo\":{\"openId\":\"openid-" + suffix + "\",\"realName\":\"张三\"}}";
        ResponseEntity<String> blockedResp = httpPost(
                "/api/distributor/v1/settlement/withdrawals", distAToken, withdrawalBody, Map.of());
        assertThat(blockedResp.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(readJson(blockedResp.getBody()).path("code").asInt()).isEqualTo(42210);

        // 分销商身份本身仍为 ACTIVE，仅结算账户状态为 FROZEN
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM dst_distributor WHERE tenant_id = ? AND id = ?",
                String.class, tenantA, distAId)).isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM stl_account WHERE tenant_id = ? AND distributor_id = ?",
                String.class, tenantA, distAId)).isEqualTo(SettlementAccountStatus.FROZEN.name());

        // 解冻后恢复正常
        ResponseEntity<String> unfreezeResp = httpPost(
                "/api/tenant/v1/settlement/accounts/" + distAId + "/unfreeze", tenantAToken,
                "{\"reason\":\"解除止付\"}", Map.of());
        assertThat(unfreezeResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readJson(unfreezeResp.getBody()).path("data").path("status").asText()).isEqualTo("NORMAL");

        ResponseEntity<String> okResp = httpPost(
                "/api/distributor/v1/settlement/withdrawals", distAToken, withdrawalBody, Map.of());
        assertThat(okResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode okData = readJson(okResp.getBody()).path("data");
        assertThat(okData.path("withdrawalStatus").asText()).isEqualTo(WithdrawalStatus.PENDING_REVIEW.name());
        long withdrawalA = okData.path("withdrawalId").asLong();

        // 分销商 B 也生成一笔提现单，供分销商 A 验证越权查询返回 404
        settlementLedgerService.applyDeltas(tenantB, distBId, "S3-B2-" + suffix, "S3-B2-BIZ-" + suffix,
                List.of(new LedgerBucketDelta(SettlementBucket.WITHDRAWABLE, LedgerBizType.COMM_SETTLE, 1000L)));
        WithdrawalOperationResult withdrawalB = withdrawalRequestService.applyWithdrawal(new ApplyWithdrawalCommand(
                tenantB, distBId, 1000L, PayoutChannel.WECHAT,
                new PayeeInfo("openid-b-" + suffix, null, null, null, "李四", null)));

        // 租户 A 携带伪造 X-Tenant-Id 查询账户列表：看不到租户 B 的任何账户
        Map<String, String> forgedHeaders = Map.of("X-Tenant-Id", String.valueOf(tenantB));
        ResponseEntity<String> accountsResp = httpGet(
                "/api/tenant/v1/settlement/accounts?pageSize=100", tenantAToken, forgedHeaders);
        assertThat(accountsResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode accountItems = readJson(accountsResp.getBody()).path("data").path("items");
        assertThat(accountItems.size()).isGreaterThanOrEqualTo(1);
        List<Long> visibleDistributorIds = new ArrayList<>();
        for (JsonNode item : accountItems) {
            assertThat(item.path("tenantId").asLong()).isEqualTo(tenantA);
            visibleDistributorIds.add(item.path("distributorId").asLong());
        }
        assertThat(visibleDistributorIds).doesNotContain(distBId);

        // 租户 A 携带伪造 X-Tenant-Id 按租户 B 的分销商查账户 -> 全 0 默认视图
        ResponseEntity<String> crossAccount = httpGet(
                "/api/tenant/v1/settlement/accounts/" + distBId, tenantAToken, forgedHeaders);
        assertThat(crossAccount.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode crossAccountData = readJson(crossAccount.getBody()).path("data");
        assertThat(crossAccountData.path("tenantId").asLong()).isEqualTo(tenantA);
        assertThat(crossAccountData.path("withdrawableAmount").asLong()).isZero();

        // 租户 A 携带伪造 X-Tenant-Id 查询流水：绝看不到租户 B 的任何流水
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_ledger_entry WHERE tenant_id = ?", Integer.class, tenantB))
                .isGreaterThan(0);
        ResponseEntity<String> ledgerResp = httpGet(
                "/api/tenant/v1/settlement/ledger?distributorId=" + distBId, tenantAToken, forgedHeaders);
        assertThat(ledgerResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readJson(ledgerResp.getBody()).path("data").path("total").asLong()).isZero();

        ResponseEntity<String> allLedgerResp = httpGet(
                "/api/tenant/v1/settlement/ledger?pageSize=100", tenantAToken, forgedHeaders);
        assertThat(allLedgerResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        for (JsonNode item : readJson(allLedgerResp.getBody()).path("data").path("items")) {
            assertThat(item.path("distributorId").asLong()).isNotEqualTo(distBId);
        }

        // 租户 B 自身可看到自己的账户与流水（确认隔离不是因数据不存在）
        ResponseEntity<String> tenantBAccounts = httpGet(
                "/api/tenant/v1/settlement/accounts?distributorId=" + distBId, tenantBToken, Map.of());
        assertThat(tenantBAccounts.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readJson(tenantBAccounts.getBody()).path("data").path("total").asLong()).isEqualTo(1);

        // 分销商 A 查他人（租户 B 的）提现详情返回 404
        ResponseEntity<String> crossWithdrawal = httpGet(
                "/api/distributor/v1/settlement/withdrawals/" + withdrawalB.withdrawalId(), distAToken, Map.of());
        assertThat(crossWithdrawal.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(readJson(crossWithdrawal.getBody()).path("code").asInt()).isEqualTo(40400);

        // 分销商 A 查自己的提现详情成功（确认隔离不是因接口失效）
        ResponseEntity<String> ownWithdrawal = httpGet(
                "/api/distributor/v1/settlement/withdrawals/" + withdrawalA, distAToken, Map.of());
        assertThat(ownWithdrawal.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readJson(ownWithdrawal.getBody()).path("data").path("withdrawal").path("id").asLong())
                .isEqualTo(withdrawalA);
    }

    @Test
    void scenario4ReadOnlyQueriesDoNotCreateAccountRows() throws Exception {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("S4_" + suffix, 0L, 0, 0L);
        String tenantCode = tenantCodes.get(tenantId);
        String mobile = "1384000" + uniqueDigits4();
        DistributorDetailView dist = createDist(tenantId, mobile);
        long distId = dist.id();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_account WHERE distributor_id = ?", Integer.class, distId)).isZero();

        String distToken = loginDistributor(tenantCode, mobile);
        ResponseEntity<String> myAccount = httpGet("/api/distributor/v1/settlement/account", distToken, Map.of());
        assertThat(myAccount.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertZeroNormalAccount(readJson(myAccount.getBody()).path("data"));

        String tenantToken = loginTenant(tenantCode, tenantAdminUsernames.get(tenantId));
        ResponseEntity<String> tenantAccount = httpGet(
                "/api/tenant/v1/settlement/accounts/" + distId, tenantToken, Map.of());
        assertThat(tenantAccount.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertZeroNormalAccount(readJson(tenantAccount.getBody()).path("data"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_account WHERE distributor_id = ?", Integer.class, distId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_ledger_entry WHERE tenant_id = ? AND distributor_id = ?",
                Integer.class, tenantId, distId)).isZero();
    }

    private static void assertZeroNormalAccount(JsonNode data) {
        assertThat(data.path("frozenAmount").asLong()).isZero();
        assertThat(data.path("withdrawableAmount").asLong()).isZero();
        assertThat(data.path("pendingWithdrawAmount").asLong()).isZero();
        assertThat(data.path("arrearsAmount").asLong()).isZero();
        assertThat(data.path("status").asText()).isEqualTo(SettlementAccountStatus.NORMAL.name());
    }

    private long createTenant(String codePrefix, long withdrawMinAmount, int withdrawFeeRateBps,
                              long withdrawAutoApproveLimit) {
        String adminUsername = "admin_" + codePrefix.toLowerCase();
        TenantSettingSnapshot setting = new TenantSettingSnapshot(
                0L, false, false, 7, 2, withdrawMinAmount, withdrawFeeRateBps, withdrawAutoApproveLimit);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                codePrefix, "结算集成测试-" + codePrefix, null, null, adminUsername, PASSWORD, null, setting),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(result.tenantId());
        tenantCodes.put(result.tenantId(), result.tenantCode());
        tenantAdminUsernames.put(result.tenantId(), result.adminUsername());
        return result.tenantId();
    }

    private DistributorDetailView createDist(long tenantId, String mobile) {
        Long tierId = tierIdsByTenant.computeIfAbsent(tenantId, id -> inTenant(id, () ->
                tenantTierService.createTier(new CreateTierCommand("T1", "一级", 1, null)).id()));
        return inTenant(tenantId, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand(mobile, PASSWORD, "nick-" + mobile.substring(7), null, tierId),
                OPERATOR_ID, CLIENT_IP));
    }

    private int countLedger(long tenantId, long distributorId, String bizType) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_ledger_entry WHERE tenant_id = ? AND distributor_id = ? AND biz_type = ?",
                Integer.class, tenantId, distributorId, bizType);
        return count == null ? 0 : count;
    }

    private int countLedgerRows(long tenantId, long distributorId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stl_ledger_entry WHERE tenant_id = ? AND distributor_id = ?",
                Integer.class, tenantId, distributorId);
        return count == null ? 0 : count;
    }

    private String loginTenant(String tenantCode, String username) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", tenantCode, "username", username, "password", PASSWORD));
        ResponseEntity<String> resp = httpPost("/api/tenant/v1/auth/login", null, body, Map.of());
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode root = readJson(resp.getBody());
        assertThat(root.path("code").asInt()).isZero();
        return root.path("data").path("token").asText();
    }

    private String loginDistributor(String tenantCode, String mobile) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "tenantCode", tenantCode, "mobile", mobile, "password", PASSWORD));
        ResponseEntity<String> resp = httpPost("/api/distributor/v1/auth/login", null, body, Map.of());
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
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
