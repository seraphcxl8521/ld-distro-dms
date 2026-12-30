package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpInterface;
import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRateLimiter;
import com.ld.dms.app.export.ExportProperties;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.application.account.SettlementAccountService;
import com.ld.dms.settlement.application.clearance.ManualClearanceResult;
import com.ld.dms.settlement.application.clearance.ManualClearanceService;
import com.ld.dms.settlement.application.payout.PayoutExecutionResult;
import com.ld.dms.settlement.application.payout.PayoutExecutionService;
import com.ld.dms.settlement.application.query.LedgerEntryView;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantAccountListQuery;
import com.ld.dms.settlement.application.query.TenantLedgerListQuery;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantSettlementQueryService;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalDetailView;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.application.withdrawal.PayeePlaintextView;
import com.ld.dms.settlement.application.withdrawal.WithdrawalOperationResult;
import com.ld.dms.settlement.application.withdrawal.WithdrawalRequestService;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantSettlementControllerTest {

    private static final long TENANT_ID = 10L;
    private static final long OPERATOR_ID = 10002L;

    private TenantSettlementQueryService queryService;
    private SettlementAccountService accountService;
    private ManualClearanceService clearanceService;
    private WithdrawalRequestService withdrawalService;
    private PayoutExecutionService payoutService;
    private CsvExportExecutor exportExecutor;
    private TenantSettlementController controller;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantControllerTestSupport.putTraceId();
        queryService = mock(TenantSettlementQueryService.class);
        accountService = mock(SettlementAccountService.class);
        clearanceService = mock(ManualClearanceService.class);
        withdrawalService = mock(WithdrawalRequestService.class);
        payoutService = mock(PayoutExecutionService.class);
        exportExecutor = spy(new CsvExportExecutor(
                mock(ExportRateLimiter.class), new ExportProperties()));
        controller = new TenantSettlementController(queryService, accountService, clearanceService,
                withdrawalService, payoutService, exportExecutor);
        mockMvc = TenantControllerTestSupport.mockMvc(controller);
    }

    @AfterEach
    void tearDown() {
        TenantControllerTestSupport.clearTraceId();
        TenantContext.clear();
    }

    @Test
    void listAccountsMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        SettlementAccountView view = new SettlementAccountView(8001L, TENANT_ID, 2001L,
                1000L, 2000L, 300L, 0L, SettlementAccountStatus.FROZEN, now);
        TenantAccountListQuery expected = new TenantAccountListQuery(
                2001L, SettlementAccountStatus.FROZEN, true, 2, 10);
        when(queryService.listAccounts(TENANT_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/settlement/accounts")
                        .param("distributorId", "2001")
                        .param("status", "FROZEN")
                        .param("hasArrears", "true")
                        .param("pageNo", "2")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").value(TenantControllerTestSupport.TRACE_ID))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].distributorId").value(2001))
                .andExpect(jsonPath("$.data.items[0].status").value("FROZEN")));
        verify(queryService).listAccounts(TENANT_ID, expected);
    }

    @Test
    void listAccountsUsesDefaultPageQueryWhenParamsAbsent() throws Exception {
        TenantAccountListQuery expected = new TenantAccountListQuery(null, null, null, 1, 20);
        when(queryService.listAccounts(TENANT_ID, expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/settlement/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageNo").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(20)));
        verify(queryService).listAccounts(TENANT_ID, expected);
    }

    @Test
    void listAccountsSkipsTotalWhenWithTotalFalse() throws Exception {
        TenantAccountListQuery expected = new TenantAccountListQuery(null, null, null, 1, 20);
        when(queryService.listAccounts(TENANT_ID, expected, false))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/settlement/accounts")
                        .param("withTotal", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(0)));
        verify(queryService).listAccounts(TENANT_ID, expected, false);
    }

    @Test
    void getAccountDelegates() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(queryService.getAccount(TENANT_ID, 2001L)).thenReturn(new SettlementAccountView(
                8001L, TENANT_ID, 2001L, 1000L, 2000L, 300L, 0L,
                SettlementAccountStatus.NORMAL, now));

        withTenantLogin(() -> mockMvc.perform(
                        get("/api/tenant/v1/settlement/accounts/2001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountId").value(8001))
                .andExpect(jsonPath("$.data.withdrawableAmount").value(2000))
                .andExpect(jsonPath("$.data.status").value("NORMAL")));
        verify(queryService).getAccount(TENANT_ID, 2001L);
    }

    @Test
    void freezeAccountDelegatesWithOperatorAndReason() throws Exception {
        when(accountService.freezeAccount(TENANT_ID, 2001L, OPERATOR_ID, "风控止付"))
                .thenReturn(new SettlementAccountSnapshot(TENANT_ID, 2001L,
                        1000L, 2000L, 300L, 0L, "FROZEN"));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/settlement/accounts/2001/freeze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"风控止付\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FROZEN"))
                .andExpect(jsonPath("$.data.frozenAmount").value(1000)));
        verify(accountService).freezeAccount(TENANT_ID, 2001L, OPERATOR_ID, "风控止付");
    }

    @Test
    void unfreezeAccountDelegatesWithOperatorAndReason() throws Exception {
        when(accountService.unfreezeAccount(TENANT_ID, 2001L, OPERATOR_ID, "解除止付"))
                .thenReturn(new SettlementAccountSnapshot(TENANT_ID, 2001L,
                        0L, 2000L, 0L, 0L, "NORMAL"));

        withTenantLogin(() -> mockMvc.perform(post("/api/tenant/v1/settlement/accounts/2001/unfreeze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"解除止付\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NORMAL"))
                .andExpect(jsonPath("$.data.frozenAmount").value(0)));
        verify(accountService).unfreezeAccount(TENANT_ID, 2001L, OPERATOR_ID, "解除止付");
    }

    @Test
    void manualClearanceDelegatesWithOperatorAndReason() throws Exception {
        SettlementAccountSnapshot snapshot = new SettlementAccountSnapshot(TENANT_ID, 2001L,
                0L, 0L, 0L, 0L, "NORMAL");
        when(clearanceService.clearAccount(TENANT_ID, 2001L, OPERATOR_ID, "核销清零"))
                .thenReturn(new ManualClearanceResult(TENANT_ID, 2001L, 1000L, 2000L, 500L, snapshot));

        withTenantLogin(() -> mockMvc.perform(
                        post("/api/tenant/v1/settlement/accounts/2001/manual-clearance")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"核销清零\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clearedFrozenAmount").value(1000))
                .andExpect(jsonPath("$.data.clearedWithdrawableAmount").value(2000))
                .andExpect(jsonPath("$.data.clearedArrearsAmount").value(500))
                .andExpect(jsonPath("$.data.accountSnapshot.status").value("NORMAL")));
        verify(clearanceService).clearAccount(TENANT_ID, 2001L, OPERATOR_ID, "核销清零");
    }

    @Test
    void listLedgerMapsQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        LedgerEntryView view = new LedgerEntryView(9001L, 8001L, 2001L,
                LedgerBizType.COMM_SETTLE, "BIZ9001", SettlementBucket.WITHDRAWABLE,
                500L, 1500L, 2000L, now);
        TenantLedgerListQuery expected = new TenantLedgerListQuery(2001L,
                LedgerBizType.COMM_SETTLE, SettlementBucket.WITHDRAWABLE, "BIZ9001",
                "createdAt", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "deltaAmount", "asc", 1, 5);
        when(queryService.listLedger(TENANT_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 1, 5));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/settlement/ledger")
                        .param("distributorId", "2001")
                        .param("bizType", "COMM_SETTLE")
                        .param("bucket", "WITHDRAWABLE")
                        .param("bizNo", "BIZ9001")
                        .param("timeField", "createdAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "deltaAmount")
                        .param("sortDir", "asc")
                        .param("pageSize", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].bizType").value("COMM_SETTLE"))
                .andExpect(jsonPath("$.data.items[0].bucket").value("WITHDRAWABLE"))
                .andExpect(jsonPath("$.data.items[0].deltaAmount").value(500)));
        verify(queryService).listLedger(TENANT_ID, expected);
    }

    @Test
    void listLedgerRejectsIllegalTimeFieldAndRangeWith400() throws Exception {
        TenantSettlementQueryService realService = new TenantSettlementQueryService(
                mock(com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper.class),
                mock(com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper.class),
                mock(com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper.class),
                mock(com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper.class));
        MockMvc realMvc = TenantControllerTestSupport.mockMvc(
                new TenantSettlementController(realService, accountService, clearanceService,
                        withdrawalService, payoutService, exportExecutor));

        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/ledger")
                        .param("timeField", "updatedAt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/ledger")
                        .param("from", "2026-01-02T00:00:00")
                        .param("to", "2026-01-01T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/ledger")
                        .param("sortBy", "bogus")
                        .param("sortDir", "asc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/withdrawals")
                        .param("timeField", "applyAmount"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/withdrawals")
                        .param("sortDir", "sideways"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/payouts")
                        .param("timeField", "reviewedAt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/payouts")
                        .param("sortBy", "bogus"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withTenantLogin(() -> realMvc.perform(get("/api/tenant/v1/settlement/payouts")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-01T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
    }

    @Test
    void listWithdrawalsMapsQueryParamsAndReturnsMaskedPayee() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        WithdrawalSummaryView view = summaryView(WithdrawalStatus.PENDING_REVIEW, now);
        TenantWithdrawalListQuery expected = new TenantWithdrawalListQuery(2001L,
                WithdrawalStatus.PENDING_REVIEW, PayoutChannel.WECHAT, "WD7001",
                "paidAt", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "actualAmount", "desc", 1, 10);
        when(queryService.listWithdrawals(TENANT_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 1, 10));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/settlement/withdrawals")
                        .param("distributorId", "2001")
                        .param("status", "PENDING_REVIEW")
                        .param("payoutChannel", "WECHAT")
                        .param("withdrawNo", "WD7001")
                        .param("timeField", "paidAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "actualAmount")
                        .param("sortDir", "desc")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].withdrawNo").value("WD7001"))
                .andExpect(jsonPath("$.data.items[0].payeeInfoMasked").value("张*三"))
                .andExpect(jsonPath("$.data.items[0].payeeInfoEncrypted").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].payeeInfo").doesNotExist()));
        verify(queryService).listWithdrawals(TENANT_ID, expected);
    }

    @Test
    void listPayoutsMapsMultiFiltersAndReturnsFullView() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        PayoutOrderView view = new PayoutOrderView(7101L, "PO7101", 7001L, 2,
                PayoutChannel.WECHAT, 990L, "TRADE7101", PayoutOrderStatus.PAID,
                null, null, null, now, null, now);
        TenantPayoutListQuery expected = new TenantPayoutListQuery("PO7101", 7001L,
                PayoutChannel.WECHAT, PayoutOrderStatus.PAID, "TRADE7101",
                "paidAt", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "amount", "asc", 2, 10);
        when(queryService.listPayouts(TENANT_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        withTenantLogin(() -> mockMvc.perform(get("/api/tenant/v1/settlement/payouts")
                        .param("payoutNo", "PO7101")
                        .param("withdrawalId", "7001")
                        .param("payoutChannel", "WECHAT")
                        .param("status", "PAID")
                        .param("channelTradeNo", "TRADE7101")
                        .param("timeField", "paidAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "amount")
                        .param("sortDir", "asc")
                        .param("pageNo", "2")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.pageNo").value(2))
                .andExpect(jsonPath("$.data.items[0].payoutNo").value("PO7101"))
                .andExpect(jsonPath("$.data.items[0].withdrawalId").value(7001))
                .andExpect(jsonPath("$.data.items[0].payoutChannel").value("WECHAT"))
                .andExpect(jsonPath("$.data.items[0].status").value("PAID"))
                .andExpect(jsonPath("$.data.items[0].channelTradeNo").value("TRADE7101"))
                .andExpect(jsonPath("$.data.items[0].paidAt").exists())
                .andExpect(jsonPath("$.data.items[0].failedAt").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].createdAt").exists()));
        verify(queryService).listPayouts(TENANT_ID, expected);
    }

    @Test
    void exportLedgerStreamsCsvWithYuanAndTimeFormatting() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        LedgerEntryView view = new LedgerEntryView(9001L, 8001L, 2001L,
                LedgerBizType.COMM_SETTLE, "BIZ9001", SettlementBucket.WITHDRAWABLE,
                -500L, 1500L, 1000L, createdAt);
        TenantLedgerListQuery expected = new TenantLedgerListQuery(2001L,
                LedgerBizType.COMM_SETTLE, SettlementBucket.WITHDRAWABLE, "BIZ9001",
                "createdAt", from, to, "createdAt", "asc", 1, CsvExportExecutor.BATCH_SIZE);
        when(queryService.countLedger(TENANT_ID, expected)).thenReturn(1L);
        when(queryService.listLedgerBatch(eq(TENANT_ID), eq(expected), eq(1), anyInt()))
                .thenReturn(List.of(view));
        when(queryService.listLedgerBatch(eq(TENANT_ID), eq(expected), eq(2), anyInt()))
                .thenReturn(List.of());

        String content = withTenantLoginResult(() -> mockMvc.perform(
                        get("/api/tenant/v1/settlement/ledger/export")
                                .param("distributorId", "2001")
                                .param("bizType", "COMM_SETTLE")
                                .param("bucket", "WITHDRAWABLE")
                                .param("bizNo", "BIZ9001")
                                .param("timeField", "createdAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "createdAt")
                                .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv; charset=UTF-8"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"settlement-ledger.csv\""))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(content).startsWith("\uFEFF");
        List<String> lines = List.of(content.substring(1).split("\r\n"));
        assertThat(lines.get(0)).isEqualTo("流水ID,账户ID,分销商ID,业务类型,业务单号,资金桶,"
                + "变动金额（元）,变动前余额（元）,变动后余额（元）,记账时间");
        assertThat(lines.get(1)).isEqualTo("9001,8001,2001,COMM_SETTLE,BIZ9001,WITHDRAWABLE,"
                + "-5.00,15.00,10.00,2026-01-01 10:00:00");
        assertThat(lines.get(1)).doesNotContain("'-5.00");

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        verify(exportExecutor).export(ctxCaptor.capture(), any(), any(), any(), any(), any());
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.TENANT);
        assertThat(ctx.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(ctx.documentType()).isEqualTo("LEDGER");
        assertThat(ctx.fileNamePrefix()).isEqualTo("settlement-ledger");
        assertThat(ctx.filterSummary())
                .contains("bizType=COMM_SETTLE")
                .contains("timeField=createdAt");
        verify(queryService).countLedger(TENANT_ID, expected);
    }

    @Test
    void exportWithdrawalsStreamsCsvWithMaskedPayeeOnly() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        WithdrawalSummaryView view = new WithdrawalSummaryView(7001L, "WD7001", 2001L, 8001L,
                1000L, 10L, 990L, PayoutChannel.WECHAT, "张*三", WithdrawalStatus.PAID,
                10002L, createdAt, createdAt.plusMinutes(5), createdAt.plusMinutes(10),
                "渠道退回", createdAt, createdAt);
        TenantWithdrawalListQuery expected = new TenantWithdrawalListQuery(2001L,
                WithdrawalStatus.PAID, PayoutChannel.WECHAT, "WD7001",
                "paidAt", from, to, "createdAt", "desc", 1, CsvExportExecutor.BATCH_SIZE);
        when(queryService.countWithdrawals(TENANT_ID, expected)).thenReturn(1L);
        when(queryService.listWithdrawalsBatch(eq(TENANT_ID), eq(expected), eq(1), anyInt()))
                .thenReturn(List.of(view));
        when(queryService.listWithdrawalsBatch(eq(TENANT_ID), eq(expected), eq(2), anyInt()))
                .thenReturn(List.of());

        String content = withTenantLoginResult(() -> mockMvc.perform(
                        get("/api/tenant/v1/settlement/withdrawals/export")
                                .param("distributorId", "2001")
                                .param("status", "PAID")
                                .param("payoutChannel", "WECHAT")
                                .param("withdrawNo", "WD7001")
                                .param("timeField", "paidAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "createdAt")
                                .param("sortDir", "desc"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"withdrawal-requests.csv\""))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        List<String> lines = List.of(content.substring(1).split("\r\n"));
        assertThat(lines.get(0)).isEqualTo("提现单ID,提现单号,分销商ID,申请金额（元）,手续费（元）,"
                + "实到金额（元）,打款渠道,收款信息（脱敏）,状态,审核人ID,审核时间,打款时间,"
                + "终止时间,驳回/终止原因,申请时间");
        assertThat(lines.get(1)).isEqualTo("7001,WD7001,2001,10.00,0.10,9.90,WECHAT,张*三,PAID,"
                + "10002,2026-01-01 10:00:00,2026-01-01 10:05:00,2026-01-01 10:10:00,"
                + "渠道退回,2026-01-01 10:00:00");
        assertThat(content).doesNotContain("payeeInfoEncrypted").doesNotContain("张三");

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        verify(exportExecutor).export(ctxCaptor.capture(), any(), any(), any(), any(), any());
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.channel()).isEqualTo(ExportChannel.TENANT);
        assertThat(ctx.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(ctx.documentType()).isEqualTo("WITHDRAWAL");
        assertThat(ctx.fileNamePrefix()).isEqualTo("withdrawal-requests");
        assertThat(ctx.filterSummary()).contains("status=PAID").doesNotContain("张*三");
        verify(queryService).countWithdrawals(TENANT_ID, expected);
    }

    @Test
    void exportPayoutsStreamsCsvWithAmountAndTimes() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        PayoutOrderView view = new PayoutOrderView(7101L, "PO7101", 7001L, 2,
                PayoutChannel.WECHAT, 990L, "TRADE7101", PayoutOrderStatus.PAY_FAILED,
                "CHANNEL_UNAVAILABLE", "通道不可用", null, null,
                now.minusMinutes(1), now);
        TenantPayoutListQuery expected = new TenantPayoutListQuery("PO7101", 7001L,
                PayoutChannel.WECHAT, PayoutOrderStatus.PAY_FAILED, "TRADE7101",
                "failedAt", from, to, "createdAt", "desc", 1, CsvExportExecutor.BATCH_SIZE);
        when(queryService.countPayouts(TENANT_ID, expected)).thenReturn(1L);
        when(queryService.listPayoutsBatch(eq(TENANT_ID), eq(expected), eq(1), anyInt()))
                .thenReturn(List.of(view));
        when(queryService.listPayoutsBatch(eq(TENANT_ID), eq(expected), eq(2), anyInt()))
                .thenReturn(List.of());

        String content = withTenantLoginResult(() -> mockMvc.perform(
                        get("/api/tenant/v1/settlement/payouts/export")
                                .param("payoutNo", "PO7101")
                                .param("withdrawalId", "7001")
                                .param("payoutChannel", "WECHAT")
                                .param("status", "PAY_FAILED")
                                .param("channelTradeNo", "TRADE7101")
                                .param("timeField", "failedAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "createdAt")
                                .param("sortDir", "desc"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"payout-orders.csv\""))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        List<String> lines = List.of(content.substring(1).split("\r\n"));
        assertThat(lines.get(0)).isEqualTo("打款单ID,打款单号,提现单ID,尝试次数,打款渠道,"
                + "打款金额（元）,通道流水号,状态,失败错误码,失败原因,打款成功时间,打款失败时间,发起时间");
        assertThat(lines.get(1)).isEqualTo("7101,PO7101,7001,2,WECHAT,9.90,TRADE7101,PAY_FAILED,"
                + "CHANNEL_UNAVAILABLE,通道不可用,,2026-01-01 09:59:00,2026-01-01 10:00:00");

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        verify(exportExecutor).export(ctxCaptor.capture(), any(), any(), any(), any(), any());
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.channel()).isEqualTo(ExportChannel.TENANT);
        assertThat(ctx.operatorId()).isEqualTo(OPERATOR_ID);
        assertThat(ctx.documentType()).isEqualTo("PAYOUT");
        assertThat(ctx.fileNamePrefix()).isEqualTo("payout-orders");
        assertThat(ctx.filterSummary()).contains("status=PAY_FAILED");
        verify(queryService).countPayouts(TENANT_ID, expected);
    }

    @Test
    void getWithdrawalDetailReturnsMaskedSummaryAndAttempts() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        WithdrawalSummaryView summary = summaryView(WithdrawalStatus.PAID, now);
        PayoutOrderView attempt = new PayoutOrderView(7101L, "PO7101", 7001L, 1,
                PayoutChannel.WECHAT, 990L, "TRADE7101", PayoutOrderStatus.PAID,
                null, null, null, now, null, now);
        when(queryService.getWithdrawalDetail(TENANT_ID, 7001L))
                .thenReturn(new WithdrawalDetailView(summary, List.of(attempt)));

        withTenantLogin(() -> mockMvc.perform(
                        get("/api/tenant/v1/settlement/withdrawals/7001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.withdrawal.withdrawNo").value("WD7001"))
                .andExpect(jsonPath("$.data.withdrawal.payeeInfoMasked").value("张*三"))
                .andExpect(jsonPath("$.data.payoutAttempts[0].payoutNo").value("PO7101"))
                .andExpect(jsonPath("$.data.payoutAttempts[0].status").value("PAID")));
        verify(queryService).getWithdrawalDetail(TENANT_ID, 7001L);
    }

    @Test
    void getPayeePlaintextDelegatesWithOperator() throws Exception {
        PayeePlaintextView view = new PayeePlaintextView(7001L, "WD7001", PayoutChannel.WECHAT,
                new PayeeInfo("open-1", null, null, null, "张三", null));
        when(withdrawalService.getPayeePlaintext(TENANT_ID, 7001L, OPERATOR_ID))
                .thenReturn(view);

        withTenantLogin(() -> mockMvc.perform(
                        get("/api/tenant/v1/settlement/withdrawals/7001/payee-plaintext"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.withdrawalId").value(7001))
                .andExpect(jsonPath("$.data.payeeInfo.realName").value("张三")));
        verify(withdrawalService).getPayeePlaintext(TENANT_ID, 7001L, OPERATOR_ID);
    }

    @Test
    void payeePlaintextReturnsForbiddenWithoutPiiDecryptPermission() throws Exception {
        StpInterface previous = SaManager.getStpInterface();
        SaManager.setStpInterface(new StpInterface() {
            @Override
            public List<String> getPermissionList(Object loginId, String loginType) {
                return List.of("settlement:read", "withdrawal:approve");
            }

            @Override
            public List<String> getRoleList(Object loginId, String loginType) {
                return List.of();
            }
        });
        try {
            IamStpKit.registerToSaManager();
            MockMvc securedMvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .addMappedInterceptors(new String[]{"/api/tenant/**"}, new SaInterceptor())
                    .build();
            withTenantLogin(() -> securedMvc.perform(
                            get("/api/tenant/v1/settlement/withdrawals/7001/payee-plaintext"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300)));
            verifyNoInteractions(withdrawalService);
        } finally {
            SaManager.setStpInterface(previous);
        }
    }

    @Test
    void approveWithdrawalApprovesInShortTxThenExecutesPayout() throws Exception {
        when(withdrawalService.approveWithdrawal(TENANT_ID, 7001L, OPERATOR_ID))
                .thenReturn(new WithdrawalOperationResult(7001L, "WD7001",
                        WithdrawalStatus.APPROVED, 1000L, 10L, 990L, false));
        PayoutExecutionResult payoutResult = new PayoutExecutionResult(7001L, 8101L,
                "PO8101", 1, PayoutOrderStatus.PAID, WithdrawalStatus.PAID,
                "TRADE8101", null, null);
        when(payoutService.executeApprovedPayout(TENANT_ID, 7001L)).thenReturn(payoutResult);

        withTenantLogin(() -> mockMvc.perform(
                        post("/api/tenant/v1/settlement/withdrawals/7001/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.withdrawalId").value(7001))
                .andExpect(jsonPath("$.data.payoutStatus").value("PAID"))
                .andExpect(jsonPath("$.data.withdrawalStatus").value("PAID"))
                .andExpect(jsonPath("$.data.channelTradeNo").value("TRADE8101")));

        InOrder order = inOrder(withdrawalService, payoutService);
        order.verify(withdrawalService).approveWithdrawal(TENANT_ID, 7001L, OPERATOR_ID);
        order.verify(payoutService).executeApprovedPayout(TENANT_ID, 7001L);
    }

    @Test
    void rejectWithdrawalDelegatesWithOperatorAndReason() throws Exception {
        when(withdrawalService.rejectWithdrawal(TENANT_ID, 7001L, OPERATOR_ID, "凭证不符"))
                .thenReturn(new WithdrawalOperationResult(7001L, "WD7001",
                        WithdrawalStatus.REJECTED, 1000L, 10L, 990L, false));

        withTenantLogin(() -> mockMvc.perform(
                        post("/api/tenant/v1/settlement/withdrawals/7001/reject")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"凭证不符\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED")));
        verify(withdrawalService).rejectWithdrawal(TENANT_ID, 7001L, OPERATOR_ID, "凭证不符");
    }

    @Test
    void retryPayoutDelegatesWithOperator() throws Exception {
        PayoutExecutionResult result = new PayoutExecutionResult(7001L, 8102L,
                "PO8102", 2, PayoutOrderStatus.PAYING, WithdrawalStatus.PAYING,
                null, null, null);
        when(payoutService.retryFailedPayout(TENANT_ID, 7001L, OPERATOR_ID)).thenReturn(result);

        withTenantLogin(() -> mockMvc.perform(
                        post("/api/tenant/v1/settlement/withdrawals/7001/retry-payout"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.payoutNo").value("PO8102"))
                .andExpect(jsonPath("$.data.attemptNo").value(2))
                .andExpect(jsonPath("$.data.payoutStatus").value("PAYING")));
        verify(payoutService).retryFailedPayout(TENANT_ID, 7001L, OPERATOR_ID);
    }

    @Test
    void terminateWithdrawalDelegatesWithOperatorAndReason() throws Exception {
        when(withdrawalService.terminateFailedWithdrawal(TENANT_ID, 7001L, OPERATOR_ID, "渠道退回"))
                .thenReturn(new WithdrawalOperationResult(7001L, "WD7001",
                        WithdrawalStatus.TERMINATED, 1000L, 10L, 990L, false));

        withTenantLogin(() -> mockMvc.perform(
                        post("/api/tenant/v1/settlement/withdrawals/7001/terminate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"渠道退回\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TERMINATED")));
        verify(withdrawalService).terminateFailedWithdrawal(
                TENANT_ID, 7001L, OPERATOR_ID, "渠道退回");
    }

    @Test
    void securedMethodsDeclareExpectedTenantPermissions() throws Exception {
        assertPermission("listAccounts", "settlement:read");
        assertPermission("getAccount", "settlement:read");
        assertPermission("freezeAccount", "withdrawal:approve");
        assertPermission("unfreezeAccount", "withdrawal:approve");
        assertPermission("clearAccount", "withdrawal:approve");
        assertPermission("listLedger", "settlement:read");
        assertPermission("listWithdrawals", "settlement:read");
        assertPermission("listPayouts", "settlement:read");
        assertExportPermission("exportLedger");
        assertExportPermission("exportWithdrawals");
        assertExportPermission("exportPayouts");
        assertPermission("getWithdrawalDetail", "settlement:read");
        assertPermission("getPayeePlaintext", "pii:decrypt");
        assertPermission("approveWithdrawal", "withdrawal:approve");
        assertPermission("rejectWithdrawal", "withdrawal:approve");
        assertPermission("retryPayout", "payout:retry");
        assertPermission("terminateWithdrawal", "withdrawal:approve");
    }

    private void withTenantLogin(Callable<?> action) throws Exception {
        TenantContext.setTenantId(TENANT_ID);
        try {
            TenantControllerTestSupport.withLogin(OPERATOR_ID, action);
        } finally {
            TenantContext.clear();
        }
    }

    private String withTenantLoginResult(Callable<String> action) throws Exception {
        TenantContext.setTenantId(TENANT_ID);
        try {
            cn.dev33.satoken.context.mock.SaTokenContextMockUtil.setMockContext();
            try {
                IamStpKit.TENANT.login(OPERATOR_ID);
                return action.call();
            } finally {
                cn.dev33.satoken.context.mock.SaTokenContextMockUtil.clearContext();
            }
        } finally {
            TenantContext.clear();
        }
    }

    private static WithdrawalSummaryView summaryView(WithdrawalStatus status, LocalDateTime now) {
        return new WithdrawalSummaryView(7001L, "WD7001", 2001L, 8001L,
                1000L, 10L, 990L, PayoutChannel.WECHAT, "张*三", status,
                null, null, null, null, null, now, now);
    }

    private static void assertExportPermission(String methodName) throws Exception {
        Method method = java.util.Arrays.stream(TenantSettlementController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly("settlement:read", "export:execute");
        assertThat(annotation.mode()).isEqualTo(cn.dev33.satoken.annotation.SaMode.AND);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }

    private static void assertPermission(String methodName, String... permissions) throws Exception {
        Method method = java.util.Arrays.stream(TenantSettlementController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow();
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertThat(annotation).as(methodName).isNotNull();
        assertThat(annotation.value()).containsExactly(permissions);
        assertThat(annotation.type()).isEqualTo(IamStpKit.TYPE_TENANT);
    }
}
