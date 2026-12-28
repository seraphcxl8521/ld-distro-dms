package com.ld.dms.app.controller.distributor;

import com.ld.dms.commission.application.query.CommissionQueryService;
import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.application.query.DistributorCommissionSummaryView;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.CommissionType;
import com.ld.dms.commission.infrastructure.entity.ReversalSourceStatus;
import com.ld.dms.common.page.PageResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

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

    private CommissionQueryService commissionQueryService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DistributorControllerTestSupport.putTraceId();
        commissionQueryService = mock(CommissionQueryService.class);
        mockMvc = DistributorControllerTestSupport.mockMvc(
                new DistributorCommissionController(commissionQueryService));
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
                new DistributorCommissionController(realService));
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
}
