package com.ld.dms.app.integration;

import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordDetailView;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.DistributorPageQuery;
import com.ld.dms.distributor.application.tenant.DistributorSummaryView;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.integration.application.callback.CallbackLogQuery;
import com.ld.dms.integration.application.callback.CallbackLogTransactionService;
import com.ld.dms.order.application.query.OrderDetailView;
import com.ld.dms.order.application.query.OrderItemRowView;
import com.ld.dms.order.application.query.OrderSummaryView;
import com.ld.dms.order.application.query.ReverseOrderSummaryView;
import com.ld.dms.order.application.query.TenantOrderItemListQuery;
import com.ld.dms.order.application.query.TenantOrderListQuery;
import com.ld.dms.order.application.query.TenantOrderQueryService;
import com.ld.dms.order.application.query.TenantReverseOrderListQuery;
import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.settlement.application.query.LedgerEntryView;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantLedgerListQuery;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantSettlementQueryService;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 演示种子真实 MySQL 8.0 + Redis 集成验证：
 * 1）demo_seed.sql 可重复导入且幂等；
 * 2）租户 1 在订单、订单行、逆向单、分润明细/冲正、资金流水、提现、打款、回调日志与待审核分销商上均有可查询数据，
 *    且账户四桶余额与流水按桶汇总一致，避免前端联调再次落回空态。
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
class DemoSeedDataMysqlRedisIntegrationTest {

    private static final long DEMO_TENANT_ID = 1L;
    private static final long ROOT_DISTRIBUTOR_ID = 4001L;
    private static final long CHILD_DISTRIBUTOR_ID = 4002L;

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

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void demoSeedIsIdempotentAndProvidesQueryableOrdersCommissionsAndSettlements() throws Exception {
        runDemoSeedTwice();

        TenantContext.runInTenant(DEMO_TENANT_ID, () -> {
            List<OrderSummaryView> orders = tenantOrderQueryService
                    .listOrders(new TenantOrderListQuery(null, null, null, null, null, null, null,
                            null, null, null, 1, 50))
                    .items();
            assertThat(orders).extracting(OrderSummaryView::orderNo)
                    .contains("DMO20260001", "DMO20260002", "DMO20260003", "DMO20260004");
            assertThat(orders).extracting(OrderSummaryView::orderStatus)
                    .contains(OrderStatus.SETTLED, OrderStatus.RECEIVED, OrderStatus.CLOSED);
            assertThat(orders.stream().filter(o -> o.settlementHold() != null && o.settlementHold()).count())
                    .isPositive();

            long receivedOrders = tenantOrderQueryService
                    .listOrders(new TenantOrderListQuery(null, null, null, OrderStatus.RECEIVED, null,
                            null, null, null, null, null, 1, 20))
                    .total();
            assertThat(receivedOrders).isGreaterThanOrEqualTo(2L);

            OrderDetailView settledOrder = tenantOrderQueryService.getOrderDetail(7001L);
            assertThat(settledOrder.items()).hasSize(2);
            assertThat(settledOrder.attributionSnapshot().chain()).hasSize(2);
            assertThat(settledOrder.reverseOrders()).isEmpty();

            OrderDetailView closedOrder = tenantOrderQueryService.getOrderDetail(7004L);
            assertThat(closedOrder.reverseOrders()).hasSize(1);
            assertThat(closedOrder.reverseOrders().get(0).reverseNo()).isEqualTo("REV20260001");

            List<OrderItemRowView> orderItems = tenantOrderQueryService
                    .listOrderItems(new TenantOrderItemListQuery(null, null, null, null, null,
                            null, null, null, null, null, null, null, 1, 50))
                    .items();
            assertThat(orderItems).hasSizeGreaterThanOrEqualTo(5);
            assertThat(orderItems).anyMatch(item -> item.skuName() != null && item.skuName().contains("轻量保温杯"));

            List<ReverseOrderSummaryView> reverseOrders = tenantOrderQueryService
                    .listReverseOrders(new TenantReverseOrderListQuery(null, null, null, null, null,
                            null, null, null, null, null, 1, 20))
                    .items();
            assertThat(reverseOrders).extracting(ReverseOrderSummaryView::reverseNo).contains("REV20260001");

            PageResult<CommissionRecordView> records = commissionQueryService.pageRecords(
                    new CommissionRecordQuery(null, null, null, null, null, null, null, 1, 50, null, null));
            assertThat(records.items()).extracting(CommissionRecordView::status)
                    .contains(CommissionStatus.SETTLED, CommissionStatus.PENDING, CommissionStatus.FULLY_REVERSED);
            assertThat(records.items()).extracting(CommissionRecordView::id)
                    .contains(7401L, 7405L, 7406L);

            CommissionRecordDetailView reversedRecord = commissionQueryService.getRecordDetail(7405L);
            assertThat(reversedRecord.record().status()).isEqualTo(CommissionStatus.FULLY_REVERSED);
            assertThat(reversedRecord.record().reversedAmount()).isEqualTo(1000L);
            assertThat(reversedRecord.reversals()).hasSize(1);

            List<CommissionReversalView> reversals = commissionQueryService.pageReversals(
                    new CommissionReversalQuery(null, null, null, null, null, null, null, 1, 50, null, null))
                    .items();
            assertThat(reversals).extracting(CommissionReversalView::id).contains(7501L);

            List<SettlementAccountView> accounts = tenantSettlementQueryService
                    .listAccounts(DEMO_TENANT_ID, null).items();
            SettlementAccountView rootAccount = findAccount(accounts, ROOT_DISTRIBUTOR_ID);
            SettlementAccountView childAccount = findAccount(accounts, CHILD_DISTRIBUTOR_ID);
            assertThat(rootAccount.frozenAmount()).isEqualTo(460L);
            assertThat(rootAccount.withdrawableAmount()).isZero();
            assertThat(rootAccount.pendingWithdrawAmount()).isEqualTo(500L);
            assertThat(childAccount.frozenAmount()).isEqualTo(400L);
            assertThat(childAccount.withdrawableAmount()).isEqualTo(2000L);
            assertThat(childAccount.pendingWithdrawAmount()).isEqualTo(3000L);

            List<LedgerEntryView> ledger = tenantSettlementQueryService
                    .listLedger(DEMO_TENANT_ID, new TenantLedgerListQuery(ROOT_DISTRIBUTOR_ID, null, null,
                            null, null, null, null, null, null, 1, 100))
                    .items();
            ledger = new java.util.ArrayList<>(ledger);
            ledger.addAll(tenantSettlementQueryService
                    .listLedger(DEMO_TENANT_ID, new TenantLedgerListQuery(CHILD_DISTRIBUTOR_ID, null, null,
                            null, null, null, null, null, null, 1, 100))
                    .items());
            assertThat(ledger).hasSizeGreaterThanOrEqualTo(18);
            assertLedgerBalancesMatchAccounts(ledger, rootAccount, childAccount);

            PageResult<WithdrawalSummaryView> pendingWithdrawals = tenantSettlementQueryService.listWithdrawals(
                    DEMO_TENANT_ID, new TenantWithdrawalListQuery(null, WithdrawalStatus.PENDING_REVIEW, null,
                            null, null, null, null, null, null, 1, 20));
            assertThat(pendingWithdrawals.total()).isGreaterThanOrEqualTo(1L);
            assertThat(pendingWithdrawals.items()).extracting(WithdrawalSummaryView::withdrawNo)
                    .contains("WD20260002");

            PageResult<PayoutOrderView> failedPayouts = tenantSettlementQueryService.listPayouts(
                    DEMO_TENANT_ID, new TenantPayoutListQuery(null, null, null, PayoutOrderStatus.PAY_FAILED,
                            null, null, null, null, null, null, 1, 20));
            assertThat(failedPayouts.total()).isGreaterThanOrEqualTo(1L);
            assertThat(failedPayouts.items()).extracting(PayoutOrderView::payoutNo).contains("PO20260002");

            PageResult<PayoutOrderView> allPayouts = tenantSettlementQueryService.listPayouts(
                    DEMO_TENANT_ID, new TenantPayoutListQuery(null, null, null, null, null,
                            null, null, null, null, null, 1, 50));
            assertThat(allPayouts.items()).extracting(PayoutOrderView::payoutNo).contains("PO20260001");

            assertThat(callbackLogTransactionService.pageCallbacks(new CallbackLogQuery(null, null, null, null,
                    null, null, null, null, 1, 20)).total()).isGreaterThanOrEqualTo(2L);

            PageResult<DistributorSummaryView> pendingDistributors = tenantDistributorService.listDistributors(
                    new DistributorPageQuery(PageQuery.of(1, 20), DistributorStatus.PENDING, null,
                            null, null, null, null));
            assertThat(pendingDistributors.total()).isGreaterThanOrEqualTo(1L);

            DistributorDetailView pending = tenantDistributorService.getDistributor(4003L);
            assertThat(pending.status()).isEqualTo(DistributorStatus.PENDING);
            return null;
        });
    }

    private void runDemoSeedTwice() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            EncodedResource seed = new EncodedResource(
                    new ClassPathResource("db/demo/demo_seed.sql"), StandardCharsets.UTF_8);
            ScriptUtils.executeSqlScript(connection, seed);
            ScriptUtils.executeSqlScript(connection, seed);
        }
    }

    private static SettlementAccountView findAccount(List<SettlementAccountView> accounts, long distributorId) {
        return accounts.stream()
                .filter(account -> account.distributorId() == distributorId)
                .findFirst()
                .orElseThrow();
    }

    private static void assertLedgerBalancesMatchAccounts(List<LedgerEntryView> ledger,
                                                         SettlementAccountView rootAccount,
                                                         SettlementAccountView childAccount) {
        Map<Long, List<LedgerEntryView>> byDistributor = ledger.stream()
                .filter(entry -> entry.distributorId() == ROOT_DISTRIBUTOR_ID
                        || entry.distributorId() == CHILD_DISTRIBUTOR_ID)
                .collect(Collectors.groupingBy(LedgerEntryView::distributorId));
        assertThat(byDistributor).containsKeys(ROOT_DISTRIBUTOR_ID, CHILD_DISTRIBUTOR_ID);

        for (var entry : byDistributor.entrySet()) {
            SettlementAccountView account = entry.getKey() == ROOT_DISTRIBUTOR_ID ? rootAccount : childAccount;
            long frozen = sumBucket(entry.getValue(), "FROZEN");
            long withdrawable = sumBucket(entry.getValue(), "WITHDRAWABLE");
            long pending = sumBucket(entry.getValue(), "PENDING_WITHDRAW");
            long arrears = sumBucket(entry.getValue(), "ARREARS");
            assertThat(frozen).as("冻结余额").isEqualTo(account.frozenAmount());
            assertThat(withdrawable).as("可提现余额").isEqualTo(account.withdrawableAmount());
            assertThat(pending).as("提现处理中余额").isEqualTo(account.pendingWithdrawAmount());
            assertThat(arrears).as("待抵扣欠款").isEqualTo(account.arrearsAmount());
        }
    }

    private static long sumBucket(List<LedgerEntryView> entries, String bucket) {
        return entries.stream()
                .filter(entry -> bucket.equals(entry.bucket() == null ? null : entry.bucket().name()))
                .mapToLong(LedgerEntryView::deltaAmount)
                .sum();
    }
}
