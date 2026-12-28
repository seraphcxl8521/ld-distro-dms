package com.ld.dms.app.controller.distributor;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;
import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportProperties;
import com.ld.dms.app.export.ExportRateLimiter;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.app.security.IamChannelInterceptor;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.settlement.application.payout.PayoutExecutionResult;
import com.ld.dms.settlement.application.payout.PayoutExecutionService;
import com.ld.dms.settlement.application.query.DistributorLedgerListQuery;
import com.ld.dms.settlement.application.query.DistributorSettlementQueryService;
import com.ld.dms.settlement.application.query.DistributorWithdrawalListQuery;
import com.ld.dms.settlement.application.query.LedgerEntryView;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.WithdrawalDetailView;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.application.withdrawal.ApplyWithdrawalCommand;
import com.ld.dms.settlement.application.withdrawal.WithdrawalOperationResult;
import com.ld.dms.settlement.application.withdrawal.WithdrawalRequestService;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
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

class DistributorSettlementControllerTest {

    private static final long TENANT_ID = 10L;
    private static final long DISTRIBUTOR_ID = 501L;

    private DistributorSettlementQueryService distributorSettlementQueryService;
    private WithdrawalRequestService withdrawalRequestService;
    private PayoutExecutionService payoutExecutionService;
    private CsvExportExecutor exportExecutor;
    private DistributorSettlementController controller;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DistributorControllerTestSupport.putTraceId();
        distributorSettlementQueryService = mock(DistributorSettlementQueryService.class);
        withdrawalRequestService = mock(WithdrawalRequestService.class);
        payoutExecutionService = mock(PayoutExecutionService.class);
        exportExecutor = spy(new CsvExportExecutor(
                mock(ExportRateLimiter.class), new ExportProperties()));
        controller = new DistributorSettlementController(
                distributorSettlementQueryService, withdrawalRequestService, payoutExecutionService,
                exportExecutor);
        mockMvc = DistributorControllerTestSupport.mockMvc(controller);
    }

    @AfterEach
    void tearDown() {
        DistributorControllerTestSupport.clearTraceId();
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void getMyAccountBindsCurrentSessionTenantAndDistributor() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        SettlementAccountView view = new SettlementAccountView(701L, TENANT_ID, DISTRIBUTOR_ID,
                1000L, 8000L, 2000L, 0L, SettlementAccountStatus.NORMAL, now);
        when(distributorSettlementQueryService.getMyAccount(TENANT_ID, DISTRIBUTOR_ID)).thenReturn(view);

        withLogin(TENANT_ID, DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/settlement/account"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.traceId").value(DistributorControllerTestSupport.TRACE_ID))
                        .andExpect(jsonPath("$.data.distributorId").value(DISTRIBUTOR_ID))
                        .andExpect(jsonPath("$.data.withdrawableAmount").value(8000))
                        .andExpect(jsonPath("$.data.status").value("NORMAL")));
        verify(distributorSettlementQueryService).getMyAccount(TENANT_ID, DISTRIBUTOR_ID);
    }

    @Test
    void listMyLedgerBindsCurrentSessionAndQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        LedgerEntryView view = new LedgerEntryView(801L, 701L, DISTRIBUTOR_ID,
                LedgerBizType.COMM_SETTLE, "ORD3001", SettlementBucket.WITHDRAWABLE,
                5000L, 1000L, 6000L, now);
        DistributorLedgerListQuery expected = new DistributorLedgerListQuery(
                LedgerBizType.COMM_SETTLE, SettlementBucket.WITHDRAWABLE, "createdAt",
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "deltaAmount", "asc", 2, 10);
        when(distributorSettlementQueryService.listMyLedger(TENANT_ID, DISTRIBUTOR_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        withLogin(TENANT_ID, DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/settlement/ledger")
                                .param("bizType", "COMM_SETTLE")
                                .param("bucket", "WITHDRAWABLE")
                                .param("timeField", "createdAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "deltaAmount")
                                .param("sortDir", "asc")
                                .param("pageNo", "2")
                                .param("pageSize", "10"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.total").value(1))
                        .andExpect(jsonPath("$.data.pageNo").value(2))
                        .andExpect(jsonPath("$.data.items[0].bizType").value("COMM_SETTLE"))
                        .andExpect(jsonPath("$.data.items[0].bucket").value("WITHDRAWABLE"))
                        .andExpect(jsonPath("$.data.items[0].deltaAmount").value(5000)));
        verify(distributorSettlementQueryService).listMyLedger(TENANT_ID, DISTRIBUTOR_ID, expected);
    }

    @Test
    void listMyLedgerAndWithdrawalsRejectIllegalWhitelistWith400() throws Exception {
        DistributorSettlementQueryService realService = new DistributorSettlementQueryService(
                mock(com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper.class),
                mock(com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper.class),
                mock(com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper.class),
                mock(com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper.class));
        MockMvc realMvc = DistributorControllerTestSupport.mockMvc(
                new DistributorSettlementController(realService, withdrawalRequestService,
                        payoutExecutionService, exportExecutor));

        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> realMvc.perform(
                        get("/api/distributor/v1/settlement/ledger").param("timeField", "paidAt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> realMvc.perform(
                        get("/api/distributor/v1/settlement/ledger").param("sortBy", "balanceAfter"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> realMvc.perform(
                        get("/api/distributor/v1/settlement/ledger").param("sortDir", "up"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> realMvc.perform(
                        get("/api/distributor/v1/settlement/withdrawals")
                                .param("timeField", "applyAmount"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> realMvc.perform(
                        get("/api/distributor/v1/settlement/withdrawals")
                                .param("sortBy", "feeAmount"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> realMvc.perform(
                        get("/api/distributor/v1/settlement/withdrawals")
                                .param("from", "2026-01-02T00:00:00")
                                .param("to", "2026-01-01T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
    }

    @Test
    void applyWithdrawalManualReviewBranchDoesNotExecutePayout() throws Exception {
        ApplyWithdrawalCommand expected = new ApplyWithdrawalCommand(
                TENANT_ID, DISTRIBUTOR_ID, 10000L, PayoutChannel.WECHAT,
                new PayeeInfo("wx-openid-123456", null, null, null, "张三", null));
        when(withdrawalRequestService.applyWithdrawal(expected)).thenReturn(new WithdrawalOperationResult(
                71L, "WD71", WithdrawalStatus.PENDING_REVIEW, 10000L, 100L, 9900L, false));

        withLogin(TENANT_ID, DISTRIBUTOR_ID,
                () -> mockMvc.perform(post("/api/distributor/v1/settlement/withdrawals")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"applyAmount":10000,"payoutChannel":"WECHAT",
                                         "payeeInfo":{"openId":"wx-openid-123456","realName":"张三"}}
                                        """))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.withdrawalId").value(71))
                        .andExpect(jsonPath("$.data.withdrawNo").value("WD71"))
                        .andExpect(jsonPath("$.data.withdrawalStatus").value("PENDING_REVIEW"))
                        .andExpect(jsonPath("$.data.applyAmount").value(10000))
                        .andExpect(jsonPath("$.data.feeAmount").value(100))
                        .andExpect(jsonPath("$.data.actualAmount").value(9900)));
        verify(withdrawalRequestService).applyWithdrawal(expected);
        verifyNoInteractions(payoutExecutionService);
    }

    @Test
    void applyWithdrawalAutoApprovedBranchExecutesPayoutImmediately() throws Exception {
        ApplyWithdrawalCommand expected = new ApplyWithdrawalCommand(
                TENANT_ID, DISTRIBUTOR_ID, 5000L, PayoutChannel.ALIPAY,
                new PayeeInfo(null, "user@example.com", null, null, "李四", null));
        when(withdrawalRequestService.applyWithdrawal(expected)).thenReturn(new WithdrawalOperationResult(
                72L, "WD72", WithdrawalStatus.APPROVED, 5000L, 50L, 4950L, true));
        when(payoutExecutionService.executeApprovedPayout(TENANT_ID, 72L)).thenReturn(new PayoutExecutionResult(
                72L, 82L, "PO82", 1, PayoutOrderStatus.PAYING, WithdrawalStatus.PAYING,
                null, "CHANNEL_UNAVAILABLE", "打款通道未配置"));

        withLogin(TENANT_ID, DISTRIBUTOR_ID,
                () -> mockMvc.perform(post("/api/distributor/v1/settlement/withdrawals")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"applyAmount":5000,"payoutChannel":"ALIPAY",
                                         "payeeInfo":{"account":"user@example.com","realName":"李四"}}
                                        """))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.withdrawalId").value(72))
                        .andExpect(jsonPath("$.data.withdrawalStatus").value("PAYING"))
                        .andExpect(jsonPath("$.data.payoutStatus").value("PAYING"))
                        .andExpect(jsonPath("$.data.payoutNo").value("PO82"))
                        .andExpect(jsonPath("$.data.attemptNo").value(1))
                        .andExpect(jsonPath("$.data.failCode").value("CHANNEL_UNAVAILABLE")));
        verify(withdrawalRequestService).applyWithdrawal(expected);
        verify(payoutExecutionService).executeApprovedPayout(TENANT_ID, 72L);
    }

    @Test
    void listMyWithdrawalsBindsCurrentSessionAndQueryParams() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        WithdrawalSummaryView view = new WithdrawalSummaryView(71L, "WD71", DISTRIBUTOR_ID, 701L,
                10000L, 100L, 9900L, PayoutChannel.WECHAT, "wx-o****3456 (张*)",
                WithdrawalStatus.PENDING_REVIEW, null, null, null, null, null, now, now);
        DistributorWithdrawalListQuery expected = new DistributorWithdrawalListQuery(
                WithdrawalStatus.PENDING_REVIEW, "reviewedAt",
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                "applyAmount", "asc", 3, 5);
        when(distributorSettlementQueryService.listMyWithdrawals(TENANT_ID, DISTRIBUTOR_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 3, 5));

        withLogin(TENANT_ID, DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/settlement/withdrawals")
                                .param("status", "PENDING_REVIEW")
                                .param("timeField", "reviewedAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "applyAmount")
                                .param("sortDir", "asc")
                                .param("pageNo", "3")
                                .param("pageSize", "5"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.total").value(1))
                        .andExpect(jsonPath("$.data.pageNo").value(3))
                        .andExpect(jsonPath("$.data.items[0].withdrawNo").value("WD71"))
                        .andExpect(jsonPath("$.data.items[0].payeeInfoMasked").value("wx-o****3456 (张*)"))
                        .andExpect(jsonPath("$.data.items[0].status").value("PENDING_REVIEW")));
        verify(distributorSettlementQueryService).listMyWithdrawals(TENANT_ID, DISTRIBUTOR_ID, expected);
    }

    @Test
    void exportMyLedgerStreamsOwnDataWithYuanAndTimeFormatting() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        LedgerEntryView view = new LedgerEntryView(801L, 701L, DISTRIBUTOR_ID,
                LedgerBizType.COMM_SETTLE, "ORD3001", SettlementBucket.WITHDRAWABLE,
                -500L, 1000L, 500L, createdAt);
        DistributorLedgerListQuery expected = new DistributorLedgerListQuery(
                LedgerBizType.COMM_SETTLE, SettlementBucket.WITHDRAWABLE, "createdAt",
                from, to, "deltaAmount", "asc", 1, CsvExportExecutor.BATCH_SIZE);
        when(distributorSettlementQueryService.countMyLedger(TENANT_ID, DISTRIBUTOR_ID, expected))
                .thenReturn(1L);
        when(distributorSettlementQueryService.listMyLedgerBatch(
                eq(TENANT_ID), eq(DISTRIBUTOR_ID), eq(expected), eq(1), anyInt()))
                .thenReturn(List.of(view));
        when(distributorSettlementQueryService.listMyLedgerBatch(
                eq(TENANT_ID), eq(DISTRIBUTOR_ID), eq(expected), eq(2), anyInt()))
                .thenReturn(List.of());

        String content = withLoginResult(() -> mockMvc.perform(
                        get("/api/distributor/v1/settlement/ledger/export")
                                .param("bizType", "COMM_SETTLE")
                                .param("bucket", "WITHDRAWABLE")
                                .param("timeField", "createdAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "deltaAmount")
                                .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv; charset=UTF-8"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"my-ledger.csv\""))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(content).startsWith("\uFEFF");
        List<String> lines = List.of(content.substring(1).split("\r\n"));
        assertThat(lines.get(0)).isEqualTo("流水ID,账户ID,分销商ID,业务类型,业务单号,资金桶,"
                + "变动金额（元）,变动前余额（元）,变动后余额（元）,记账时间");
        assertThat(lines.get(1)).isEqualTo("801,701,501,COMM_SETTLE,ORD3001,WITHDRAWABLE,"
                + "-5.00,10.00,5.00,2026-01-01 10:00:00");
        assertThat(lines.get(1)).doesNotContain("'-5.00");

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        verify(exportExecutor).export(ctxCaptor.capture(), any(), any(), any(), any(), any());
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.DISTRIBUTOR);
        assertThat(ctx.operatorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(ctx.documentType()).isEqualTo("LEDGER");
        assertThat(ctx.fileNamePrefix()).isEqualTo("my-ledger");
        assertThat(ctx.filterSummary()).contains("bizType=COMM_SETTLE").contains("timeField=createdAt");
        verify(distributorSettlementQueryService).countMyLedger(TENANT_ID, DISTRIBUTOR_ID, expected);
    }

    @Test
    void exportMyWithdrawalsStreamsOwnDataWithMaskedPayeeOnly() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        WithdrawalSummaryView view = new WithdrawalSummaryView(71L, "WD71", DISTRIBUTOR_ID, 701L,
                10000L, 100L, 9900L, PayoutChannel.WECHAT, "wx-o****3456 (张*)",
                WithdrawalStatus.PAID, 10002L, createdAt, createdAt.plusMinutes(5),
                createdAt.plusMinutes(10), "渠道退回", createdAt, createdAt);
        DistributorWithdrawalListQuery expected = new DistributorWithdrawalListQuery(
                WithdrawalStatus.PAID, "paidAt", from, to, "applyAmount", "asc",
                1, CsvExportExecutor.BATCH_SIZE);
        when(distributorSettlementQueryService.countMyWithdrawals(TENANT_ID, DISTRIBUTOR_ID, expected))
                .thenReturn(1L);
        when(distributorSettlementQueryService.listMyWithdrawalsBatch(
                eq(TENANT_ID), eq(DISTRIBUTOR_ID), eq(expected), eq(1), anyInt()))
                .thenReturn(List.of(view));
        when(distributorSettlementQueryService.listMyWithdrawalsBatch(
                eq(TENANT_ID), eq(DISTRIBUTOR_ID), eq(expected), eq(2), anyInt()))
                .thenReturn(List.of());

        String content = withLoginResult(() -> mockMvc.perform(
                        get("/api/distributor/v1/settlement/withdrawals/export")
                                .param("status", "PAID")
                                .param("timeField", "paidAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("sortBy", "applyAmount")
                                .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"my-withdrawals.csv\""))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));

        List<String> lines = List.of(content.substring(1).split("\r\n"));
        assertThat(lines.get(0)).isEqualTo("提现单ID,提现单号,分销商ID,申请金额（元）,手续费（元）,"
                + "实到金额（元）,打款渠道,收款信息（脱敏）,状态,审核人ID,审核时间,打款时间,"
                + "终止时间,驳回/终止原因,申请时间");
        assertThat(lines.get(1)).isEqualTo("71,WD71,501,100.00,1.00,99.00,WECHAT,"
                + "wx-o****3456 (张*),PAID,10002,2026-01-01 10:00:00,2026-01-01 10:05:00,"
                + "2026-01-01 10:10:00,渠道退回,2026-01-01 10:00:00");
        assertThat(content).doesNotContain("wx-openid-123456").doesNotContain("payeeInfoEncrypted");

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        verify(exportExecutor).export(ctxCaptor.capture(), any(), any(), any(), any(), any());
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.DISTRIBUTOR);
        assertThat(ctx.operatorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(ctx.documentType()).isEqualTo("WITHDRAWAL");
        assertThat(ctx.fileNamePrefix()).isEqualTo("my-withdrawals");
        assertThat(ctx.filterSummary()).contains("status=PAID").doesNotContain("张*");
        verify(distributorSettlementQueryService)
                .countMyWithdrawals(TENANT_ID, DISTRIBUTOR_ID, expected);
    }

    @Test
    void exportEndpointsRequireFromAndToWindow() throws Exception {
        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> mockMvc.perform(
                        get("/api/distributor/v1/settlement/ledger/export"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        withLogin(TENANT_ID, DISTRIBUTOR_ID, () -> mockMvc.perform(
                        get("/api/distributor/v1/settlement/withdrawals/export")
                                .param("from", "2026-01-01T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000)));
        verifyNoInteractions(distributorSettlementQueryService);
    }

    @Test
    void getMyWithdrawalDetailBindsCurrentSession() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        WithdrawalSummaryView summary = new WithdrawalSummaryView(71L, "WD71", DISTRIBUTOR_ID, 701L,
                10000L, 100L, 9900L, PayoutChannel.WECHAT, "wx-o****3456 (张*)",
                WithdrawalStatus.PAY_FAILED, null, null, null, null, null, now, now);
        PayoutOrderView attempt = new PayoutOrderView(82L, "PO82", 71L, 1, PayoutChannel.WECHAT,
                9900L, null, PayoutOrderStatus.PAY_FAILED, "CHANNEL_UNAVAILABLE", "打款通道未配置",
                null, null, now, now);
        WithdrawalDetailView detail = new WithdrawalDetailView(summary, List.of(attempt));
        when(distributorSettlementQueryService.getMyWithdrawalDetail(TENANT_ID, DISTRIBUTOR_ID, 71L))
                .thenReturn(detail);

        withLogin(TENANT_ID, DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/settlement/withdrawals/71"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.withdrawal.withdrawNo").value("WD71"))
                        .andExpect(jsonPath("$.data.payoutAttempts[0].payoutNo").value("PO82"))
                        .andExpect(jsonPath("$.data.payoutAttempts[0].status").value("PAY_FAILED"))
                        .andExpect(jsonPath("$.data.payoutAttempts[0].failCode").value("CHANNEL_UNAVAILABLE")));
        verify(distributorSettlementQueryService).getMyWithdrawalDetail(TENANT_ID, DISTRIBUTOR_ID, 71L);
    }

    @Test
    void unauthenticatedRequestIsRejectedWith401() throws Exception {
        SaTokenContextMockUtil.setMockContext();
        try {
            mockMvc.perform(get("/api/distributor/v1/settlement/account"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(40100));
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
        verifyNoInteractions(distributorSettlementQueryService, withdrawalRequestService, payoutExecutionService);
    }

    @Test
    void crossChannelTenantTokenIsRejectedWith403() throws Exception {
        SaTokenContext previousContext = SaManager.getSaTokenContext();
        SaTokenDao previousDao = SaManager.getSaTokenDao();
        SaManager.setSaTokenContext(new SaTokenContextForSpringInJakartaServlet());
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        IamStpKit.registerToSaManager();
        try {
            TenantQueryFacade tenantQueryFacade = mock(TenantQueryFacade.class);
            when(tenantQueryFacade.isTenantActive(anyLong())).thenReturn(true);
            MockMvc guardedMvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .addMappedInterceptors(new String[]{"/api/distributor/**"},
                            new IamChannelInterceptor(tenantQueryFacade))
                    .build();
            String tenantToken = withServletContext(() -> {
                IamStpKit.TENANT.login(9001L);
                IamStpKit.TENANT.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, TENANT_ID);
                return IamStpKit.TENANT.getTokenValue();
            });

            guardedMvc.perform(get("/api/distributor/v1/settlement/account")
                            .header("Authorization", "Bearer " + tenantToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(40300));
        } finally {
            SaManager.setSaTokenContext(previousContext);
            SaManager.setSaTokenDao(previousDao);
            IamStpKit.registerToSaManager();
        }
        verifyNoInteractions(distributorSettlementQueryService, withdrawalRequestService, payoutExecutionService);
    }

    private static void withLogin(long tenantId, long distributorId, Callable<?> action) throws Exception {
        SaTokenContextMockUtil.setMockContext();
        try {
            IamStpKit.DISTRIBUTOR.login(distributorId);
            IamStpKit.DISTRIBUTOR.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
            action.call();
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }

    private String withLoginResult(Callable<String> action) throws Exception {
        SaTokenContextMockUtil.setMockContext();
        try {
            IamStpKit.DISTRIBUTOR.login(DISTRIBUTOR_ID);
            IamStpKit.DISTRIBUTOR.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, TENANT_ID);
            return action.call();
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }

    private static String withServletContext(Supplier<String> action) {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest(), new MockHttpServletResponse()));
        try {
            return action.get();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
