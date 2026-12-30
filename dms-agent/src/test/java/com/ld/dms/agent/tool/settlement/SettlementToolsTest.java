package com.ld.dms.agent.tool.settlement;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.settlement.api.SettlementOverviewStats;
import com.ld.dms.settlement.api.SettlementQueryFacade;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantAccountListQuery;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.tenant.api.TenantPermission;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SettlementToolsTest {

    private static final String READ = TenantPermission.SETTLEMENT_READ.code();

    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());

    private static PrincipalContext principal(Set<String> authorities, Set<String> domains) {
        return new PrincipalContext("7", "21", "TENANT", authorities,
                Map.of("domains", domains), false, PrincipalContext.ActorType.AGENT);
    }

    private static AiToolContext context(Set<String> authorities, Set<String> domains) {
        return new AiToolContext(principal(authorities, domains), AiToolChannel.MCP, "mcp-client", "grant-1");
    }

    private static AiToolContext permitted() {
        return context(Set.of(READ), Set.of("settlement"));
    }

    private static Map<String, Object> args(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(ToolExecutionResult result) {
        assertThat(result.success()).isTrue();
        return (Map<String, Object>) result.data();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> data) {
        return (List<Map<String, Object>>) data.get("items");
    }

    private static int errorCode(Throwable ex) {
        return ((AiException) ex).getCode();
    }

    @Test
    void settlementToolsRequireSettlementAuthorityAndDomain() {
        SettlementQueryFacade facade = mock(SettlementQueryFacade.class);
        DmsSearchSettlementAccountsTool accounts = new DmsSearchSettlementAccountsTool(facade, sanitizer);
        DmsSearchWithdrawalsAndPayoutsTool flows = new DmsSearchWithdrawalsAndPayoutsTool(facade, sanitizer);

        assertThat(accounts.name()).isEqualTo("dms_search_settlement_accounts");
        assertThat(accounts.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        assertThat(accounts.requiredAuthorities()).containsExactly(READ);
        assertThat(accounts.channels()).containsExactly(AiToolChannel.MCP);
        assertThat(flows.name()).isEqualTo("dms_search_withdrawals_and_payouts");
        assertThat(flows.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        assertThat(flows.requiredAuthorities()).containsExactly(READ);
        assertThat(flows.channels()).containsExactly(AiToolChannel.MCP);

        assertThat(accounts.isVisibleTo(principal(Set.of(READ), Set.of("settlement")))).isTrue();
        assertThat(accounts.isVisibleTo(principal(Set.of(READ), Set.of("commission")))).isFalse();
        assertThat(accounts.isVisibleTo(principal(Set.of("commission:record:read"), Set.of("settlement")))).isFalse();
        assertThat(accounts.isVisibleTo(null)).isFalse();
        assertThat(flows.isVisibleTo(principal(Set.of(READ), Set.of("settlement")))).isTrue();
        assertThat(flows.isVisibleTo(principal(Set.of(READ), Set.of("order")))).isFalse();
        assertThat(flows.isVisibleTo(principal(Set.of(), Set.of("settlement")))).isFalse();

        assertThatThrownBy(() -> accounts.execute(context(Set.of(READ), Set.of("commission")), Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(SettlementToolsTest::errorCode)
                .isEqualTo(403);
        assertThatThrownBy(() -> flows.execute(context(Set.of("order:read"), Set.of("settlement")), Map.of()))
                .isInstanceOf(AiException.class)
                .extracting(SettlementToolsTest::errorCode)
                .isEqualTo(403);
        verifyNoMoreInteractions(facade);
    }

    @Test
    void searchAccountsReturnsFourBucketsAndDebtFlagsWithPagination() {
        SettlementQueryFacade facade = mock(SettlementQueryFacade.class);
        LocalDateTime updated = LocalDateTime.of(2026, 12, 15, 11, 20);
        SettlementAccountView account = new SettlementAccountView(11L, 7L, 31L, 1200L, 3400L, 500L, 800L,
                SettlementAccountStatus.FROZEN, updated);
        when(facade.pageAccounts(eq(7L), any(TenantAccountListQuery.class)))
                .thenReturn(new PageResult<>(List.of(account), 1L, 2, 50))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));
        DmsSearchSettlementAccountsTool tool = new DmsSearchSettlementAccountsTool(facade, sanitizer);

        ToolExecutionResult execution = tool.execute(permitted(), args(
                "distributorId", 31,
                "status", "frozen",
                "hasArrears", true,
                "page", 2,
                "size", 50));

        ArgumentCaptor<TenantAccountListQuery> captor = ArgumentCaptor.forClass(TenantAccountListQuery.class);
        verify(facade).pageAccounts(eq(7L), captor.capture());
        TenantAccountListQuery query = captor.getValue();
        assertThat(query.distributorId()).isEqualTo(31L);
        assertThat(query.status()).isEqualTo(SettlementAccountStatus.FROZEN);
        assertThat(query.hasArrears()).isTrue();
        assertThat(query.pageNo()).isEqualTo(2);
        assertThat(query.pageSize()).isEqualTo(50);

        Map<String, Object> data = data(execution);
        assertThat(data).containsEntry("amountUnit", "CENT").containsEntry("total", 1L)
                .containsEntry("page", 2).containsEntry("size", 50);
        Map<String, Object> row = items(data).getFirst();
        assertThat(row).containsEntry("accountId", 11L)
                .containsEntry("distributorId", 31L)
                .containsEntry("frozenAmountCents", 1200L)
                .containsEntry("withdrawableAmountCents", 3400L)
                .containsEntry("pendingWithdrawAmountCents", 500L)
                .containsEntry("arrearsAmountCents", 800L)
                .containsEntry("hasArrears", true)
                .containsEntry("status", "FROZEN")
                .containsEntry("updatedAt", "2026-12-15T11:20:00");

        ToolExecutionResult defaultPage = tool.execute(permitted(), Map.of());
        verify(facade, org.mockito.Mockito.times(2)).pageAccounts(eq(7L), captor.capture());
        assertThat(captor.getValue().pageNo()).isEqualTo(1);
        assertThat(captor.getValue().pageSize()).isEqualTo(20);
        assertThat(captor.getValue().distributorId()).isNull();
        assertThat(captor.getValue().status()).isNull();
        assertThat(captor.getValue().hasArrears()).isNull();
        assertThat(data(defaultPage)).containsEntry("page", 1).containsEntry("size", 20);

        List<Map<String, Object>> invalidArguments = List.of(
                Map.of("size", 51),
                Map.of("status", "BLOCKED"),
                Map.of("hasArrears", "maybe"),
                Map.of("distributorId", 0));
        for (Map<String, Object> args : invalidArguments) {
            assertThatThrownBy(() -> tool.execute(permitted(), args))
                    .as("arguments %s", args)
                    .isInstanceOf(AiException.class)
                    .extracting(SettlementToolsTest::errorCode)
                    .isEqualTo(400);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchWithdrawalsMasksPayeeAndIncludesApprovalStatus() {
        SettlementQueryFacade facade = mock(SettlementQueryFacade.class);
        LocalDateTime created = LocalDateTime.of(2026, 12, 5, 9, 0);
        LocalDateTime reviewedAt = LocalDateTime.of(2026, 12, 6, 9, 0);
        WithdrawalSummaryView withdrawal = new WithdrawalSummaryView(41L, "WD20261205001", 31L, 11L,
                10000L, 100L, 9900L, PayoutChannel.WECHAT, "13812345678", WithdrawalStatus.PAYING,
                88L, reviewedAt, null, null, "退回原因：13812345678 已失效", created, created);
        when(facade.pageWithdrawals(eq(7L), any(TenantWithdrawalListQuery.class)))
                .thenReturn(new PageResult<>(List.of(withdrawal), 1L, 1, 20));
        when(facade.getOverviewStats(7L)).thenReturn(new SettlementOverviewStats(2L, 3L, 4L, 5L));
        DmsSearchWithdrawalsAndPayoutsTool tool = new DmsSearchWithdrawalsAndPayoutsTool(facade, sanitizer);

        ToolExecutionResult execution = tool.execute(permitted(), args(
                "distributorId", 31,
                "status", "PAYING",
                "payoutChannel", "wechat",
                "timeField", "reviewedAt",
                "from", "2026-12-01T00:00:00",
                "to", "2026-12-31T00:00:00",
                "sortBy", "applyAmount",
                "sortDir", "desc"));

        ArgumentCaptor<TenantWithdrawalListQuery> captor = ArgumentCaptor.forClass(TenantWithdrawalListQuery.class);
        verify(facade).pageWithdrawals(eq(7L), captor.capture());
        verify(facade, never()).pagePayouts(anyLong(), any());
        verify(facade).getOverviewStats(7L);
        TenantWithdrawalListQuery query = captor.getValue();
        assertThat(query.distributorId()).isEqualTo(31L);
        assertThat(query.status()).isEqualTo(WithdrawalStatus.PAYING);
        assertThat(query.payoutChannel()).isEqualTo(PayoutChannel.WECHAT);
        assertThat(query.timeField()).isEqualTo("reviewedAt");
        assertThat(query.from()).isEqualTo(LocalDateTime.of(2026, 12, 1, 0, 0));
        assertThat(query.to()).isEqualTo(LocalDateTime.of(2026, 12, 31, 0, 0));
        assertThat(query.sortBy()).isEqualTo("applyAmount");
        assertThat(query.sortDir()).isEqualTo("DESC");
        assertThat(query.pageNo()).isEqualTo(1);
        assertThat(query.pageSize()).isEqualTo(20);

        Map<String, Object> data = data(execution);
        assertThat(data).containsEntry("recordType", "WITHDRAWAL").containsEntry("amountUnit", "CENT")
                .containsEntry("total", 1L).containsEntry("page", 1).containsEntry("size", 20);
        Map<String, Object> row = items(data).getFirst();
        assertThat(row).containsEntry("withdrawalId", 41L)
                .containsEntry("withdrawNo", "WD20261205001")
                .containsEntry("distributorId", 31L)
                .containsEntry("accountId", 11L)
                .containsEntry("applyAmountCents", 10000L)
                .containsEntry("feeAmountCents", 100L)
                .containsEntry("actualAmountCents", 9900L)
                .containsEntry("payoutChannel", "WECHAT")
                .containsEntry("payeeInfoMasked", "138****5678")
                .containsEntry("status", "PAYING")
                .containsEntry("reviewerId", 88L)
                .containsEntry("reviewedAt", "2026-12-06T09:00:00")
                .containsEntry("paidAt", null)
                .containsEntry("terminatedAt", null)
                .containsEntry("rejectOrTerminateReason", "退回原因：138****5678 已失效")
                .containsEntry("createdAt", "2026-12-05T09:00:00");
        Map<String, Object> overview = (Map<String, Object>) data.get("overview");
        assertThat(overview).containsEntry("pendingWithdrawCount", 3L)
                .containsEntry("failedPayoutCount", 4L)
                .containsEntry("stuckPayingPayoutCount", 5L)
                .doesNotContainKey("arrearsAccountCount");
        assertThat(String.valueOf(execution.data())).doesNotContain("13812345678");
        assertThat(row).doesNotContainKeys("payeeInfoPlaintext", "payeeInfoEncrypted", "payeeInfo");
    }

    @Test
    void searchPayoutsReturnsFailureAndStuckPayingDetails() {
        SettlementQueryFacade facade = mock(SettlementQueryFacade.class);
        LocalDateTime created = LocalDateTime.of(2026, 12, 7, 10, 0);
        LocalDateTime failedAt = LocalDateTime.of(2026, 12, 7, 10, 0, 5);
        LocalDateTime nextQueryAt = LocalDateTime.of(2026, 12, 8, 10, 0);
        PayoutOrderView failed = new PayoutOrderView(51L, "PA20261207001", 41L, 2, PayoutChannel.ALIPAY,
                9900L, "TRADE-998877", PayoutOrderStatus.PAY_FAILED, "CHANNEL_BALANCE_NOT_ENOUGH",
                "渠道余额不足", null, null, failedAt, created);
        PayoutOrderView paying = new PayoutOrderView(52L, "PA20261207002", 42L, 1, PayoutChannel.BANK,
                20000L, null, PayoutOrderStatus.PAYING, null, null, nextQueryAt, null, null, created);
        when(facade.pagePayouts(eq(7L), any(TenantPayoutListQuery.class)))
                .thenReturn(new PageResult<>(List.of(failed, paying), 2L, 1, 20));
        when(facade.getOverviewStats(7L)).thenReturn(new SettlementOverviewStats(0L, 1L, 2L, 3L));
        DmsSearchWithdrawalsAndPayoutsTool tool = new DmsSearchWithdrawalsAndPayoutsTool(facade, sanitizer);

        ToolExecutionResult execution = tool.execute(permitted(), args(
                "recordType", "PAYOUT",
                "withdrawalId", 41L,
                "payoutChannel", "ALIPAY",
                "status", "PAY_FAILED",
                "payoutNo", "PA2026",
                "channelTradeNo", "TRADE",
                "timeField", "failedAt",
                "sortBy", "attemptNo"));

        ArgumentCaptor<TenantPayoutListQuery> captor = ArgumentCaptor.forClass(TenantPayoutListQuery.class);
        verify(facade).pagePayouts(eq(7L), captor.capture());
        verify(facade, never()).pageWithdrawals(anyLong(), any());
        TenantPayoutListQuery query = captor.getValue();
        assertThat(query.withdrawalId()).isEqualTo(41L);
        assertThat(query.payoutChannel()).isEqualTo(PayoutChannel.ALIPAY);
        assertThat(query.status()).isEqualTo(PayoutOrderStatus.PAY_FAILED);
        assertThat(query.payoutNo()).isEqualTo("PA2026");
        assertThat(query.channelTradeNo()).isEqualTo("TRADE");
        assertThat(query.timeField()).isEqualTo("failedAt");
        assertThat(query.sortBy()).isEqualTo("attemptNo");
        assertThat(query.pageNo()).isEqualTo(1);
        assertThat(query.pageSize()).isEqualTo(20);

        Map<String, Object> data = data(execution);
        assertThat(data).containsEntry("recordType", "PAYOUT").containsEntry("amountUnit", "CENT")
                .containsEntry("total", 2L);
        List<Map<String, Object>> rows = items(data);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("payoutId", 51L)
                .containsEntry("payoutNo", "PA20261207001")
                .containsEntry("withdrawalId", 41L)
                .containsEntry("attemptNo", 2)
                .containsEntry("payoutChannel", "ALIPAY")
                .containsEntry("amountCents", 9900L)
                .containsEntry("channelTradeNo", "TRADE-998877")
                .containsEntry("status", "PAY_FAILED")
                .containsEntry("failCode", "CHANNEL_BALANCE_NOT_ENOUGH")
                .containsEntry("failMessage", "渠道余额不足")
                .containsEntry("nextQueryAt", null)
                .containsEntry("paidAt", null)
                .containsEntry("failedAt", "2026-12-07T10:00:05")
                .containsEntry("createdAt", "2026-12-07T10:00:00");
        assertThat(rows.get(1)).containsEntry("payoutId", 52L)
                .containsEntry("withdrawalId", 42L)
                .containsEntry("attemptNo", 1)
                .containsEntry("status", "PAYING")
                .containsEntry("nextQueryAt", "2026-12-08T10:00:00")
                .containsEntry("channelTradeNo", null);
    }

    @Test
    void flowSearchRejectsMismatchedFiltersInvalidEnumsAndOversizedPagination() {
        SettlementQueryFacade facade = mock(SettlementQueryFacade.class);
        DmsSearchWithdrawalsAndPayoutsTool tool = new DmsSearchWithdrawalsAndPayoutsTool(facade, sanitizer);
        AiToolContext ctx = permitted();

        List<Map<String, Object>> invalidArguments = List.of(
                Map.of("size", 51),
                Map.of("status", "INIT"),
                Map.of("recordType", "PAYOUT", "status", "PENDING_REVIEW"),
                Map.of("recordType", "PAYOUT", "distributorId", 1),
                Map.of("recordType", "PAYOUT", "withdrawNo", "WD1"),
                Map.of("withdrawalId", 1),
                Map.of("payoutNo", "PA1"),
                Map.of("channelTradeNo", "TRADE1"),
                Map.of("recordType", "PAYOUT", "sortBy", "applyAmount"),
                Map.of("recordType", "PAYOUT", "timeField", "reviewedAt"),
                Map.of("timeField", "failedAt"),
                Map.of("sortDir", "sideways"),
                Map.of("payoutChannel", "CASH"),
                Map.of("recordType", "OTHER"),
                Map.of("from", "2026-12-31T00:00:00", "to", "2026-12-01T00:00:00"),
                Map.of("from", "not-a-time"),
                Map.of("distributorId", 0));
        for (Map<String, Object> args : invalidArguments) {
            assertThatThrownBy(() -> tool.execute(ctx, args))
                    .as("arguments %s", args)
                    .isInstanceOf(AiException.class)
                    .extracting(SettlementToolsTest::errorCode)
                    .isEqualTo(400);
        }
        verify(facade, never()).pageWithdrawals(anyLong(), any());
        verify(facade, never()).pagePayouts(anyLong(), any());
        verify(facade, never()).getOverviewStats(anyLong());
    }
}
