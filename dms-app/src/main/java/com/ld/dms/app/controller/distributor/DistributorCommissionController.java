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
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/distributor/v1/commission")
public class DistributorCommissionController {

    private final CommissionQueryService commissionQueryService;

    public DistributorCommissionController(CommissionQueryService commissionQueryService) {
        this.commissionQueryService = commissionQueryService;
    }

    @GetMapping("/records")
    public ApiResponse<PageResult<CommissionRecordView>> listMyRecords(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) CommissionStatus status,
            @RequestParam(required = false) CommissionType commissionType,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        PageQuery page = PageQuery.of(pageNo, pageSize).validate();
        return DistributorControllerSupport.success(commissionQueryService.pageDistributorRecords(
                distributorId, new CommissionRecordQuery(orderId, distributorId, status, commissionType,
                        timeField, from, to, page.pageNo(), page.pageSize(), sortBy, sortDir)));
    }

    @GetMapping("/reversals")
    public ApiResponse<PageResult<CommissionReversalView>> listMyReversals(
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Long reverseOrderId,
            @RequestParam(required = false) ReversalSourceStatus sourceStatus,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir) {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        PageQuery page = PageQuery.of(pageNo, pageSize).validate();
        return DistributorControllerSupport.success(commissionQueryService.pageDistributorReversals(
                distributorId, new CommissionReversalQuery(orderId, reverseOrderId, distributorId, sourceStatus,
                        timeField, from, to, page.pageNo(), page.pageSize(), sortBy, sortDir)));
    }

    @GetMapping("/summary")
    public ApiResponse<DistributorCommissionSummaryView> getMySummary() {
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return DistributorControllerSupport.success(
                commissionQueryService.getDistributorSummary(distributorId));
    }
}
