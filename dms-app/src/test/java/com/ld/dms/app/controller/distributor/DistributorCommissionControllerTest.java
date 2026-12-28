package com.ld.dms.app.controller.distributor;

import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.application.query.DistributorCommissionSummaryView;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import jakarta.servlet.http.HttpServletResponse;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DistributorCommissionControllerTest {

    private static final long DISTRIBUTOR_ID = 501L;
    private static final long OTHER_DISTRIBUTOR_ID = 999L;

    private static final long TENANT_ID = 10L;

    private CommissionQueryService commissionQueryService;
    private CsvExportExecutor exportExecutor;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DistributorControllerTestSupport.putTraceId();
        commissionQueryService = mock(CommissionQueryService.class);
        exportExecutor = mock(CsvExportExecutor.class);
        mockMvc = DistributorControllerTestSupport.mockMvc(
                new DistributorCommissionController(commissionQueryService, exportExecutor));
    }

    @AfterEach
    void tearDown() {
        DistributorControllerTestSupport.clearTraceId();
    }

    @Test
    void listMyRecordsReturnsCurrentDistributorRecords() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionRecordView view = new CommissionRecordView(9001L, 3001L, 4001L, DISTRIBUTOR_ID,
                CommissionType.DIRECT, 1, 10000L, 500, 500L, 0L, CommissionStatus.PENDING,
                null, now, now, now);
        CommissionRecordQuery expected = new CommissionRecordQuery(3001L, DISTRIBUTOR_ID,
                CommissionStatus.PENDING, CommissionType.DIRECT,
                "settledAt", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                2, 10, "commissionAmount", "asc");
        when(commissionQueryService.pageDistributorRecords(DISTRIBUTOR_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 2, 10));

        DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/commission/records")
                                .param("orderId", "3001")
                                .param("status", "PENDING")
                                .param("commissionType", "DIRECT")
                                .param("timeField", "settledAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("pageNo", "2")
                                .param("pageSize", "10")
                                .param("sortBy", "commissionAmount")
                                .param("sortDir", "asc"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.traceId").value(DistributorControllerTestSupport.TRACE_ID))
                        .andExpect(jsonPath("$.data.total").value(1))
                        .andExpect(jsonPath("$.data.pageNo").value(2))
                        .andExpect(jsonPath("$.data.items[0].id").value(9001))
                        .andExpect(jsonPath("$.data.items[0].beneficiaryDistributorId").value(DISTRIBUTOR_ID))
                        .andExpect(jsonPath("$.data.items[0].commissionAmount").value(500)));
        verify(commissionQueryService).pageDistributorRecords(DISTRIBUTOR_ID, expected);
    }

    @Test
    void listMyRecordsIgnoresForeignBeneficiaryDistributorIdParam() throws Exception {
        CommissionRecordQuery expected = new CommissionRecordQuery(
                null, DISTRIBUTOR_ID, null, null, null, null, null, 1, 20, null, null);
        when(commissionQueryService.pageDistributorRecords(DISTRIBUTOR_ID, expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/commission/records")
                                .param("beneficiaryDistributorId", String.valueOf(OTHER_DISTRIBUTOR_ID)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0)));
        verify(commissionQueryService).pageDistributorRecords(DISTRIBUTOR_ID, expected);
    }

    @Test
    void listMyReversalsReturnsCurrentDistributorReversals() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 10, 0);
        CommissionReversalView view = new CommissionReversalView(9101L, 6001L, 3001L, 4001L,
                9001L, DISTRIBUTOR_ID, 200L, ReversalSourceStatus.FROZEN, now, now);
        CommissionReversalQuery expected = new CommissionReversalQuery(3001L, 6001L, DISTRIBUTOR_ID,
                ReversalSourceStatus.FROZEN,
                "createdAt", LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0),
                3, 5, "reversalAmount", "desc");
        when(commissionQueryService.pageDistributorReversals(DISTRIBUTOR_ID, expected))
                .thenReturn(new PageResult<>(List.of(view), 1L, 3, 5));

        DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/commission/reversals")
                                .param("orderId", "3001")
                                .param("reverseOrderId", "6001")
                                .param("sourceStatus", "FROZEN")
                                .param("timeField", "createdAt")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-02T00:00:00")
                                .param("pageNo", "3")
                                .param("pageSize", "5")
                                .param("sortBy", "reversalAmount")
                                .param("sortDir", "desc"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.total").value(1))
                        .andExpect(jsonPath("$.data.pageNo").value(3))
                        .andExpect(jsonPath("$.data.items[0].id").value(9101))
                        .andExpect(jsonPath("$.data.items[0].beneficiaryDistributorId").value(DISTRIBUTOR_ID))
                        .andExpect(jsonPath("$.data.items[0].reversalAmount").value(200))
                        .andExpect(jsonPath("$.data.items[0].sourceStatus").value("FROZEN")));
        verify(commissionQueryService).pageDistributorReversals(DISTRIBUTOR_ID, expected);
    }

    @Test
    void listMyReversalsIgnoresForeignBeneficiaryDistributorIdParam() throws Exception {
        CommissionReversalQuery expected = new CommissionReversalQuery(
                null, null, DISTRIBUTOR_ID, null, null, null, null, 1, 20, null, null);
        when(commissionQueryService.pageDistributorReversals(DISTRIBUTOR_ID, expected))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/commission/reversals")
                                .param("beneficiaryDistributorId", String.valueOf(OTHER_DISTRIBUTOR_ID)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0)));
        verify(commissionQueryService).pageDistributorReversals(DISTRIBUTOR_ID, expected);
    }

    @Test
    @SuppressWarnings("unchecked")
    void exportMyRecordsDelegatesToExecutorAndLocksCurrentDistributor() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        CommissionRecordView view = new CommissionRecordView(9001L, 3001L, 4001L, DISTRIBUTOR_ID,
                CommissionType.DIRECT, 1, 10000L, 500, 500L, 250L, CommissionStatus.FULLY_REVERSED,
                LocalDateTime.of(2026, 1, 1, 10, 5, 6), LocalDateTime.of(2026, 1, 1, 11, 7, 8),
                LocalDateTime.of(2026, 1, 1, 9, 0, 0), LocalDateTime.of(2026, 1, 1, 9, 0, 1));
        CommissionRecordQuery expected = new CommissionRecordQuery(3001L, DISTRIBUTOR_ID,
                CommissionStatus.FULLY_REVERSED, CommissionType.DIRECT, "reversedAt", from, to,
                null, null, "reversedAt", "desc");
        when(commissionQueryService.countDistributorRecords(DISTRIBUTOR_ID, expected)).thenReturn(1L);
        when(commissionQueryService.listDistributorRecordBatch(
                DISTRIBUTOR_ID, expected, 1, CsvExportExecutor.BATCH_SIZE)).thenReturn(List.of(view));

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        ArgumentCaptor<LongSupplier> countCaptor = ArgumentCaptor.forClass(LongSupplier.class);
        ArgumentCaptor<BiFunction<Integer, Integer, List<CommissionRecordView>>> batchCaptor =
                ArgumentCaptor.forClass(BiFunction.class);
        ArgumentCaptor<List<String>> headersCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Function<CommissionRecordView, List<CsvCell>>> rowMapperCaptor =
                ArgumentCaptor.forClass(Function.class);

        withDistributorExport(() -> mockMvc.perform(get("/api/distributor/v1/commission/records/export")
                        .param("orderId", "3001")
                        .param("beneficiaryDistributorId", String.valueOf(OTHER_DISTRIBUTOR_ID))
                        .param("status", "FULLY_REVERSED")
                        .param("commissionType", "DIRECT")
                        .param("timeField", "reversedAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "reversedAt")
                        .param("sortDir", "desc"))
                .andExpect(status().isOk()));

        verify(exportExecutor).export(ctxCaptor.capture(), countCaptor.capture(), batchCaptor.capture(),
                headersCaptor.capture(), rowMapperCaptor.capture(), any(HttpServletResponse.class));
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.DISTRIBUTOR);
        assertThat(ctx.operatorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(ctx.documentType()).isEqualTo("COMMISSION_RECORD");
        assertThat(ctx.fileNamePrefix()).isEqualTo("my-commission-records");
        assertThat(ctx.filterSummary()).isEqualTo(
                "orderId=3001,beneficiaryDistributorId=501,status=FULLY_REVERSED,commissionType=DIRECT,"
                        + "timeField=reversedAt,from=2026-01-01T00:00,to=2026-01-02T00:00,"
                        + "sortBy=reversedAt,sortDir=desc");
        assertThat(ctx.from()).isEqualTo(from);
        assertThat(ctx.to()).isEqualTo(to);
        assertThat(headersCaptor.getValue()).containsExactly(
                "分润明细ID", "订单ID", "订单行ID", "受益分销商ID", "分润类型", "层级深度",
                "分润基数（元）", "分润比例（%）", "分润金额（元）", "累计冲正金额（元）",
                "状态", "结算完成时间", "全额冲正时间", "生成时间");
        assertThat(countCaptor.getValue().getAsLong()).isEqualTo(1L);
        assertThat(batchCaptor.getValue().apply(1, CsvExportExecutor.BATCH_SIZE)).containsExactly(view);
        verify(commissionQueryService).countDistributorRecords(DISTRIBUTOR_ID, expected);
        verify(commissionQueryService).listDistributorRecordBatch(
                DISTRIBUTOR_ID, expected, 1, CsvExportExecutor.BATCH_SIZE);
        assertThat(rowMapperCaptor.getValue().apply(view)).containsExactly(
                CsvCell.text("9001"),
                CsvCell.text("3001"),
                CsvCell.text("4001"),
                CsvCell.text("501"),
                CsvCell.text("DIRECT"),
                CsvCell.text("1"),
                CsvCell.number("100.00"),
                CsvCell.text("5.00%"),
                CsvCell.number("5.00"),
                CsvCell.number("2.50"),
                CsvCell.text("FULLY_REVERSED"),
                CsvCell.text("2026-01-01 10:05:06"),
                CsvCell.text("2026-01-01 11:07:08"),
                CsvCell.text("2026-01-01 09:00:00"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void exportMyReversalsDelegatesToExecutorAndLocksCurrentDistributor() throws Exception {
        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 2, 0, 0);
        CommissionReversalView view = new CommissionReversalView(9101L, 6001L, 3001L, 4001L,
                9001L, DISTRIBUTOR_ID, 200L, ReversalSourceStatus.SETTLED,
                LocalDateTime.of(2026, 1, 2, 3, 4, 5), LocalDateTime.of(2026, 1, 2, 3, 4, 6));
        CommissionReversalQuery expected = new CommissionReversalQuery(3001L, 6001L, DISTRIBUTOR_ID,
                ReversalSourceStatus.SETTLED, "createdAt", from, to, null, null, "reversalAmount", "asc");
        when(commissionQueryService.countDistributorReversals(DISTRIBUTOR_ID, expected)).thenReturn(1L);
        when(commissionQueryService.listDistributorReversalBatch(
                DISTRIBUTOR_ID, expected, 1, CsvExportExecutor.BATCH_SIZE)).thenReturn(List.of(view));

        ArgumentCaptor<ExportRequestContext> ctxCaptor = ArgumentCaptor.forClass(ExportRequestContext.class);
        ArgumentCaptor<LongSupplier> countCaptor = ArgumentCaptor.forClass(LongSupplier.class);
        ArgumentCaptor<BiFunction<Integer, Integer, List<CommissionReversalView>>> batchCaptor =
                ArgumentCaptor.forClass(BiFunction.class);
        ArgumentCaptor<List<String>> headersCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Function<CommissionReversalView, List<CsvCell>>> rowMapperCaptor =
                ArgumentCaptor.forClass(Function.class);

        withDistributorExport(() -> mockMvc.perform(get("/api/distributor/v1/commission/reversals/export")
                        .param("orderId", "3001")
                        .param("reverseOrderId", "6001")
                        .param("beneficiaryDistributorId", String.valueOf(OTHER_DISTRIBUTOR_ID))
                        .param("sourceStatus", "SETTLED")
                        .param("timeField", "createdAt")
                        .param("from", "2026-01-01T00:00:00")
                        .param("to", "2026-01-02T00:00:00")
                        .param("sortBy", "reversalAmount")
                        .param("sortDir", "asc"))
                .andExpect(status().isOk()));

        verify(exportExecutor).export(ctxCaptor.capture(), countCaptor.capture(), batchCaptor.capture(),
                headersCaptor.capture(), rowMapperCaptor.capture(), any(HttpServletResponse.class));
        ExportRequestContext ctx = ctxCaptor.getValue();
        assertThat(ctx.tenantId()).isEqualTo(TENANT_ID);
        assertThat(ctx.channel()).isEqualTo(ExportChannel.DISTRIBUTOR);
        assertThat(ctx.operatorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(ctx.documentType()).isEqualTo("COMMISSION_REVERSAL");
        assertThat(ctx.fileNamePrefix()).isEqualTo("my-commission-reversals");
        assertThat(ctx.filterSummary()).isEqualTo(
                "orderId=3001,reverseOrderId=6001,beneficiaryDistributorId=501,sourceStatus=SETTLED,"
                        + "timeField=createdAt,from=2026-01-01T00:00,to=2026-01-02T00:00,"
                        + "sortBy=reversalAmount,sortDir=asc");
        assertThat(ctx.from()).isEqualTo(from);
        assertThat(ctx.to()).isEqualTo(to);
        assertThat(headersCaptor.getValue()).containsExactly(
                "冲正流水ID", "逆向订单ID", "订单ID", "订单行ID", "原分润明细ID",
                "受益分销商ID", "冲正金额（元）", "冲正来源状态", "冲正时间");
        assertThat(countCaptor.getValue().getAsLong()).isEqualTo(1L);
        assertThat(batchCaptor.getValue().apply(1, CsvExportExecutor.BATCH_SIZE)).containsExactly(view);
        verify(commissionQueryService).countDistributorReversals(DISTRIBUTOR_ID, expected);
        verify(commissionQueryService).listDistributorReversalBatch(
                DISTRIBUTOR_ID, expected, 1, CsvExportExecutor.BATCH_SIZE);
        assertThat(rowMapperCaptor.getValue().apply(view)).containsExactly(
                CsvCell.text("9101"),
                CsvCell.text("6001"),
                CsvCell.text("3001"),
                CsvCell.text("4001"),
                CsvCell.text("9001"),
                CsvCell.text("501"),
                CsvCell.number("2.00"),
                CsvCell.text("SETTLED"),
                CsvCell.text("2026-01-02 03:04:05"));
    }

    @Test
    void getMySummaryReturnsCurrentDistributorSummary() throws Exception {
        DistributorCommissionSummaryView summary = new DistributorCommissionSummaryView(
                1500L, 8000L, 200L, 2L, 3L);
        when(commissionQueryService.getDistributorSummary(DISTRIBUTOR_ID)).thenReturn(summary);

        DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID,
                () -> mockMvc.perform(get("/api/distributor/v1/commission/summary"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.pendingAmount").value(1500))
                        .andExpect(jsonPath("$.data.settledNetAmount").value(8000))
                        .andExpect(jsonPath("$.data.totalReversedAmount").value(200))
                        .andExpect(jsonPath("$.data.pendingCount").value(2))
                        .andExpect(jsonPath("$.data.settledCount").value(3)));
        verify(commissionQueryService).getDistributorSummary(DISTRIBUTOR_ID);
    }

    @Test
    void readOnlyEndpointsRejectPostWith405() throws Exception {
        DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID, () -> {
            for (String path : List.of("/records", "/reversals", "/summary")) {
                mockMvc.perform(post("/api/distributor/v1/commission" + path))
                        .andExpect(status().isMethodNotAllowed())
                        .andExpect(jsonPath("$.code").value(40500));
            }
            return null;
        });
        verifyNoInteractions(commissionQueryService);
    }

    @Test
    void listEndpointsRejectInvalidQueryParamsWith400() throws Exception {
        com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper recordMapper =
                mock(com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper.class);
        com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper reversalMapper =
                mock(com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper.class);
        CommissionQueryService realService = new CommissionQueryService(recordMapper, reversalMapper);
        MockMvc realMvc = DistributorControllerTestSupport.mockMvc(
                new DistributorCommissionController(realService, exportExecutor));
        com.ld.dms.common.tenant.TenantContext.setTenantId(10L);
        try {
            DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID, () -> {
                realMvc.perform(get("/api/distributor/v1/commission/records")
                                .param("timeField", "paidAt"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/distributor/v1/commission/records")
                                .param("sortBy", "created_at"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/distributor/v1/commission/records")
                                .param("sortDir", "up"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/distributor/v1/commission/records")
                                .param("from", "2026-01-02T00:00:00")
                                .param("to", "2026-01-01T00:00:00"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/distributor/v1/commission/reversals")
                                .param("timeField", "settledAt"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/distributor/v1/commission/reversals")
                                .param("sortBy", "commissionAmount"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                realMvc.perform(get("/api/distributor/v1/commission/reversals")
                                .param("from", "2026-01-01T00:00:00")
                                .param("to", "2026-01-01T00:00:00"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(40000));
                return null;
            });
        } finally {
            com.ld.dms.common.tenant.TenantContext.clear();
        }
        verifyNoInteractions(recordMapper, reversalMapper);
    }

    @Test
    void pageSizeAboveMaximumReturns400() throws Exception {
        DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID, () -> {
            mockMvc.perform(get("/api/distributor/v1/commission/records")
                            .param("pageSize", "101"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40000));
            mockMvc.perform(get("/api/distributor/v1/commission/reversals")
                            .param("pageSize", "101"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40000));
            return null;
        });
        verifyNoInteractions(commissionQueryService);
    }

    private void withDistributorExport(Callable<?> action) throws Exception {
        TenantContext.setTenantId(TENANT_ID);
        try {
            DistributorControllerTestSupport.withLogin(DISTRIBUTOR_ID, action);
        } finally {
            TenantContext.clear();
        }
    }
}
