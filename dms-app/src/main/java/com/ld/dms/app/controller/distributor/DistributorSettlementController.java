package com.ld.dms.app.controller.distributor;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.settlement.application.payout.PayoutExecutionResult;
import com.ld.dms.settlement.application.payout.PayoutExecutionService;
import com.ld.dms.settlement.application.query.DistributorLedgerListQuery;
import com.ld.dms.settlement.application.query.DistributorSettlementQueryService;
import com.ld.dms.settlement.application.query.DistributorWithdrawalListQuery;
import com.ld.dms.settlement.application.query.LedgerEntryView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.WithdrawalDetailView;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.application.withdrawal.ApplyWithdrawalCommand;
import com.ld.dms.settlement.application.withdrawal.WithdrawalOperationResult;
import com.ld.dms.settlement.application.withdrawal.WithdrawalRequestService;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.PayeeInfo;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/distributor/v1/settlement")
public class DistributorSettlementController {

    private final DistributorSettlementQueryService distributorSettlementQueryService;
    private final WithdrawalRequestService withdrawalRequestService;
    private final PayoutExecutionService payoutExecutionService;

    public DistributorSettlementController(DistributorSettlementQueryService distributorSettlementQueryService,
                                           WithdrawalRequestService withdrawalRequestService,
                                           PayoutExecutionService payoutExecutionService) {
        this.distributorSettlementQueryService = distributorSettlementQueryService;
        this.withdrawalRequestService = withdrawalRequestService;
        this.payoutExecutionService = payoutExecutionService;
    }

    @GetMapping("/account")
    public ApiResponse<SettlementAccountView> getMyAccount() {
        SessionContext session = currentSession();
        return DistributorControllerSupport.success(
                distributorSettlementQueryService.getMyAccount(session.tenantId(), session.distributorId()));
    }

    @GetMapping("/ledger")
    public ApiResponse<PageResult<LedgerEntryView>> listMyLedger(
            @RequestParam(required = false) LedgerBizType bizType,
            @RequestParam(required = false) SettlementBucket bucket,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        SessionContext session = currentSession();
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return DistributorControllerSupport.success(distributorSettlementQueryService.listMyLedger(
                session.tenantId(), session.distributorId(),
                new DistributorLedgerListQuery(bizType, bucket, timeField, from, to,
                        sortBy, sortDir, page.pageNo(), page.pageSize())));
    }

    @PostMapping("/withdrawals")
    public ApiResponse<ApplyWithdrawalResponse> applyWithdrawal(
            @Valid @RequestBody ApplyWithdrawalRequest request) {
        SessionContext session = currentSession();
        ApplyWithdrawalRequest.PayeeInfoRequest payee = request.payeeInfo();
        WithdrawalOperationResult result = withdrawalRequestService.applyWithdrawal(
                new ApplyWithdrawalCommand(
                        session.tenantId(),
                        session.distributorId(),
                        request.applyAmount(),
                        request.payoutChannel(),
                        new PayeeInfo(payee.openId(), payee.account(), payee.bankName(),
                                payee.cardNo(), payee.realName(), payee.accountName())));
        if (!result.autoApproved()) {
            return DistributorControllerSupport.success(toResponse(result, null));
        }
        PayoutExecutionResult payout = payoutExecutionService.executeApprovedPayout(
                session.tenantId(), result.withdrawalId());
        return DistributorControllerSupport.success(toResponse(result, payout));
    }

    @GetMapping("/withdrawals")
    public ApiResponse<PageResult<WithdrawalSummaryView>> listMyWithdrawals(
            @RequestParam(required = false) WithdrawalStatus status,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        SessionContext session = currentSession();
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return DistributorControllerSupport.success(distributorSettlementQueryService.listMyWithdrawals(
                session.tenantId(), session.distributorId(),
                new DistributorWithdrawalListQuery(status, timeField, from, to,
                        sortBy, sortDir, page.pageNo(), page.pageSize())));
    }

    @GetMapping("/withdrawals/{id}")
    public ApiResponse<WithdrawalDetailView> getMyWithdrawalDetail(@PathVariable long id) {
        SessionContext session = currentSession();
        return DistributorControllerSupport.success(distributorSettlementQueryService.getMyWithdrawalDetail(
                session.tenantId(), session.distributorId(), id));
    }

    private static SessionContext currentSession() {
        Long tenantId = IamStpKit.getTenantIdFromTokenSession(IamStpKit.DISTRIBUTOR);
        if (tenantId == null || tenantId <= 0) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        long distributorId = IamStpKit.DISTRIBUTOR.getLoginIdAsLong();
        return new SessionContext(tenantId, distributorId);
    }

    private static ApplyWithdrawalResponse toResponse(WithdrawalOperationResult result,
                                                      PayoutExecutionResult payout) {
        return new ApplyWithdrawalResponse(
                result.withdrawalId(),
                result.withdrawNo(),
                result.applyAmount(),
                result.feeAmount(),
                result.actualAmount(),
                payout == null ? result.status() : payout.withdrawalStatus(),
                payout == null ? null : payout.payoutStatus(),
                payout == null ? null : payout.payoutNo(),
                payout == null ? 0 : payout.attemptNo(),
                payout == null ? null : payout.channelTradeNo(),
                payout == null ? null : payout.failCode(),
                payout == null ? null : payout.failMessage());
    }

    private record SessionContext(long tenantId, long distributorId) {
    }
}
