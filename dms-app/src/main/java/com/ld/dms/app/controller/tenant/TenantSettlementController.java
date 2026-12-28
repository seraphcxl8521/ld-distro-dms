package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.response.ApiResponse;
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
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/tenant/v1/settlement")
public class TenantSettlementController {

    private final TenantSettlementQueryService tenantSettlementQueryService;
    private final SettlementAccountService settlementAccountService;
    private final ManualClearanceService manualClearanceService;
    private final WithdrawalRequestService withdrawalRequestService;
    private final PayoutExecutionService payoutExecutionService;

    public TenantSettlementController(TenantSettlementQueryService tenantSettlementQueryService,
                                      SettlementAccountService settlementAccountService,
                                      ManualClearanceService manualClearanceService,
                                      WithdrawalRequestService withdrawalRequestService,
                                      PayoutExecutionService payoutExecutionService) {
        this.tenantSettlementQueryService = tenantSettlementQueryService;
        this.settlementAccountService = settlementAccountService;
        this.manualClearanceService = manualClearanceService;
        this.withdrawalRequestService = withdrawalRequestService;
        this.payoutExecutionService = payoutExecutionService;
    }

    @SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/accounts")
    public ApiResponse<PageResult<SettlementAccountView>> listAccounts(
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) SettlementAccountStatus status,
            @RequestParam(required = false) Boolean hasArrears,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(tenantSettlementQueryService.listAccounts(
                currentTenantId(), new TenantAccountListQuery(distributorId, status, hasArrears,
                        page.pageNo(), page.pageSize())));
    }

    @SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/accounts/{distributorId}")
    public ApiResponse<SettlementAccountView> getAccount(@PathVariable long distributorId) {
        return TenantControllerSupport.success(
                tenantSettlementQueryService.getAccount(currentTenantId(), distributorId));
    }

    @SaCheckPermission(value = "withdrawal:approve", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/accounts/{distributorId}/freeze")
    public ApiResponse<SettlementAccountSnapshot> freezeAccount(@PathVariable long distributorId,
                                                                @RequestBody SettlementReasonRequest request) {
        return TenantControllerSupport.success(settlementAccountService.freezeAccount(
                currentTenantId(), distributorId, currentOperatorId(), request.reason()));
    }

    @SaCheckPermission(value = "withdrawal:approve", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/accounts/{distributorId}/unfreeze")
    public ApiResponse<SettlementAccountSnapshot> unfreezeAccount(@PathVariable long distributorId,
                                                                  @RequestBody SettlementReasonRequest request) {
        return TenantControllerSupport.success(settlementAccountService.unfreezeAccount(
                currentTenantId(), distributorId, currentOperatorId(), request.reason()));
    }

    @SaCheckPermission(value = "withdrawal:approve", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/accounts/{distributorId}/manual-clearance")
    public ApiResponse<ManualClearanceResult> clearAccount(@PathVariable long distributorId,
                                                           @RequestBody SettlementReasonRequest request) {
        return TenantControllerSupport.success(manualClearanceService.clearAccount(
                currentTenantId(), distributorId, currentOperatorId(), request.reason()));
    }

    @SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/ledger")
    public ApiResponse<PageResult<LedgerEntryView>> listLedger(
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) LedgerBizType bizType,
            @RequestParam(required = false) SettlementBucket bucket,
            @RequestParam(required = false) String bizNo,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(tenantSettlementQueryService.listLedger(
                currentTenantId(), new TenantLedgerListQuery(distributorId, bizType, bucket, bizNo,
                        timeField, from, to, sortBy, sortDir, page.pageNo(), page.pageSize())));
    }

    @SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/withdrawals")
    public ApiResponse<PageResult<WithdrawalSummaryView>> listWithdrawals(
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) WithdrawalStatus status,
            @RequestParam(required = false) PayoutChannel payoutChannel,
            @RequestParam(required = false) String withdrawNo,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(tenantSettlementQueryService.listWithdrawals(
                currentTenantId(), new TenantWithdrawalListQuery(distributorId, status, payoutChannel,
                        withdrawNo, timeField, from, to, sortBy, sortDir, page.pageNo(), page.pageSize())));
    }

    @SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/payouts")
    public ApiResponse<PageResult<PayoutOrderView>> listPayouts(
            @RequestParam(required = false) String payoutNo,
            @RequestParam(required = false) Long withdrawalId,
            @RequestParam(required = false) PayoutChannel payoutChannel,
            @RequestParam(required = false) PayoutOrderStatus status,
            @RequestParam(required = false) String channelTradeNo,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        return TenantControllerSupport.success(tenantSettlementQueryService.listPayouts(
                currentTenantId(), new TenantPayoutListQuery(payoutNo, withdrawalId, payoutChannel, status,
                        channelTradeNo, timeField, from, to, sortBy, sortDir, page.pageNo(), page.pageSize())));
    }

    @SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/withdrawals/{id}")
    public ApiResponse<WithdrawalDetailView> getWithdrawalDetail(@PathVariable long id) {
        return TenantControllerSupport.success(
                tenantSettlementQueryService.getWithdrawalDetail(currentTenantId(), id));
    }

    @SaCheckPermission(value = "pii:decrypt", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/withdrawals/{id}/payee-plaintext")
    public ApiResponse<PayeePlaintextView> getPayeePlaintext(@PathVariable long id) {
        return TenantControllerSupport.success(withdrawalRequestService.getPayeePlaintext(
                currentTenantId(), id, currentOperatorId()));
    }

    @SaCheckPermission(value = "withdrawal:approve", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/withdrawals/{id}/approve")
    public ApiResponse<PayoutExecutionResult> approveWithdrawal(@PathVariable long id) {
        long tenantId = currentTenantId();
        long operatorId = currentOperatorId();
        withdrawalRequestService.approveWithdrawal(tenantId, id, operatorId);
        return TenantControllerSupport.success(payoutExecutionService.executeApprovedPayout(tenantId, id));
    }

    @SaCheckPermission(value = "withdrawal:approve", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/withdrawals/{id}/reject")
    public ApiResponse<WithdrawalOperationResult> rejectWithdrawal(@PathVariable long id,
                                                                   @RequestBody SettlementReasonRequest request) {
        return TenantControllerSupport.success(withdrawalRequestService.rejectWithdrawal(
                currentTenantId(), id, currentOperatorId(), request.reason()));
    }

    @SaCheckPermission(value = "payout:retry", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/withdrawals/{id}/retry-payout")
    public ApiResponse<PayoutExecutionResult> retryPayout(@PathVariable long id) {
        return TenantControllerSupport.success(payoutExecutionService.retryFailedPayout(
                currentTenantId(), id, currentOperatorId()));
    }

    @SaCheckPermission(value = "withdrawal:approve", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/withdrawals/{id}/terminate")
    public ApiResponse<WithdrawalOperationResult> terminateWithdrawal(@PathVariable long id,
                                                                       @RequestBody SettlementReasonRequest request) {
        return TenantControllerSupport.success(withdrawalRequestService.terminateFailedWithdrawal(
                currentTenantId(), id, currentOperatorId(), request.reason()));
    }

    private static long currentTenantId() {
        return TenantContext.requireTenantId();
    }

    private static long currentOperatorId() {
        return IamStpKit.TENANT.getLoginIdAsLong();
    }
}
