package com.ld.dms.app.controller.distributor;

import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.distributor.application.portal.DirectSubordinateView;
import com.ld.dms.distributor.application.portal.DistributorPortalService;
import com.ld.dms.distributor.application.portal.DistributorProfileView;
import com.ld.dms.distributor.application.portal.DistributorUpgradeProgressView;
import com.ld.dms.distributor.domain.DistributorStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DistributorPortalControllerTest {

    private DistributorPortalService distributorPortalService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DistributorControllerTestSupport.putTraceId();
        distributorPortalService = mock(DistributorPortalService.class);
        mockMvc = DistributorControllerTestSupport.mockMvc(
                new DistributorPortalController(distributorPortalService));
    }

    @AfterEach
    void tearDown() {
        DistributorControllerTestSupport.clearTraceId();
    }

    @Test
    void profileDelegatesWithCurrentLoginId() throws Exception {
        DistributorProfileView view = new DistributorProfileView(501L, "D20260001", "INV001",
                "138****8000", "nick", DistributorStatus.ACTIVE, 3L, 1, 1000L, 2, 5);
        when(distributorPortalService.getProfile(501L)).thenReturn(view);

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/portal/profile"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.traceId").value(DistributorControllerTestSupport.TRACE_ID))
                        .andExpect(jsonPath("$.data.distributorNo").value("D20260001"))
                        .andExpect(jsonPath("$.data.mobileMasked").value("138****8000"))
                        .andExpect(jsonPath("$.data.directActiveCount").value(5)));
        verify(distributorPortalService).getProfile(501L);
    }

    @Test
    void listDirectSubordinatesMapsPageParamsAndDelegates() throws Exception {
        DirectSubordinateView subordinate = new DirectSubordinateView(601L, "D20260002", "sub",
                "139****9000", DistributorStatus.ACTIVE, 3L, 1, LocalDateTime.of(2026, 1, 1, 0, 0));
        when(distributorPortalService.listDirectSubordinates(501L, PageQuery.of(2, 10)))
                .thenReturn(new PageResult<>(List.of(subordinate), 1L, 2, 10));

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/portal/team/direct")
                                .param("pageNo", "2")
                                .param("pageSize", "10"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.total").value(1))
                        .andExpect(jsonPath("$.data.pageNo").value(2))
                        .andExpect(jsonPath("$.data.items[0].distributorNo").value("D20260002"))
                        .andExpect(jsonPath("$.data.items[0].mobileMasked").value("139****9000")));
        verify(distributorPortalService).listDirectSubordinates(501L, new PageQuery(2, 10));
    }

    @Test
    void listDirectSubordinatesUsesDefaultPageQueryWhenParamsAbsent() throws Exception {
        when(distributorPortalService.listDirectSubordinates(501L, PageQuery.of(null, null)))
                .thenReturn(new PageResult<>(List.of(), 0L, 1, 20));

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/portal/team/direct"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.pageNo").value(1))
                        .andExpect(jsonPath("$.data.pageSize").value(20)));
        verify(distributorPortalService).listDirectSubordinates(501L, new PageQuery(1, 20));
    }

    @Test
    void upgradeProgressDelegatesWithCurrentLoginId() throws Exception {
        DistributorUpgradeProgressView view = new DistributorUpgradeProgressView(
                3L, 1, "T1", 1000L, 2, 5, 4L, "T2", 2, 2000L, 5, 10, 1000L, 3, 5);
        when(distributorPortalService.getUpgradeProgress(501L)).thenReturn(view);

        DistributorControllerTestSupport.withLogin(501L,
                () -> mockMvc.perform(get("/api/distributor/v1/portal/upgrade-progress"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.currentTierLevel").value(1))
                        .andExpect(jsonPath("$.data.nextTierName").value("T2"))
                        .andExpect(jsonPath("$.data.salesAmountGap").value(1000)));
        verify(distributorPortalService).getUpgradeProgress(501L);
    }
}
