package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.export.ExportFormatters;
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
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/tenant/v1/settlement")
public class TenantSettlementController {

    private final TenantSettlementQueryService tenantSettlementQueryService;
    private final SettlementAccountService settlementAccountService;
    private final ManualClearanceService manualClearanceService;
    private final WithdrawalRequestService withdrawalRequestService;
    private final PayoutExecutionService payoutExecutionService;
    private final CsvExportExecutor csvExportExecutor;

    public TenantSettlementController(TenantSettlementQueryService tenantSettlementQueryService,
                                      SettlementAccountService settlementAccountService,
                                      ManualClearanceService manualClearanceService,
                                      WithdrawalRequestService withdrawalRequestService,
                                      PayoutExecutionService payoutExecutionService,
                                      CsvExportExecutor csvExportExecutor) {
        this.tenantSettlementQueryService = tenantSettlementQueryService;
        this.settlementAccountService = settlementAccountService;
        this.manualClearanceService = manualClearanceService;
        this.withdrawalRequestService = withdrawalRequestService;
        this.payoutExecutionService = payoutExecutionService;
        this.csvExportExecutor = csvExportExecutor;
    }

    @SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/accounts")
    public ApiResponse<PageResult<SettlementAccountView>> listAccounts(
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) SettlementAccountStatus status,
            @RequestParam(required = false) Boolean hasArrears,
            @RequestParam(required = false) Integer pageNo,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        TenantAccountListQuery query = new TenantAccountListQuery(distributorId, status, hasArrears,
                page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? tenantSettlementQueryService.listAccounts(currentTenantId(), query, false)
                : tenantSettlementQueryService.listAccounts(currentTenantId(), query));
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
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        TenantLedgerListQuery query = new TenantLedgerListQuery(distributorId, bizType, bucket, bizNo,
                timeField, from, to, sortBy, sortDir, page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? tenantSettlementQueryService.listLedger(currentTenantId(), query, false)
                : tenantSettlementQueryService.listLedger(currentTenantId(), query));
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
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        TenantWithdrawalListQuery query = new TenantWithdrawalListQuery(distributorId, status, payoutChannel,
                withdrawNo, timeField, from, to, sortBy, sortDir, page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? tenantSettlementQueryService.listWithdrawals(currentTenantId(), query, false)
                : tenantSettlementQueryService.listWithdrawals(currentTenantId(), query));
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
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) Boolean withTotal) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        TenantPayoutListQuery query = new TenantPayoutListQuery(payoutNo, withdrawalId, payoutChannel, status,
                channelTradeNo, timeField, from, to, sortBy, sortDir, page.pageNo(), page.pageSize());
        return TenantControllerSupport.success(Boolean.FALSE.equals(withTotal)
                ? tenantSettlementQueryService.listPayouts(currentTenantId(), query, false)
                : tenantSettlementQueryService.listPayouts(currentTenantId(), query));
    }

    @SaCheckPermission(value = {"settlement:read", "export:execute"}, mode = SaMode.AND,
            type = IamStpKit.TYPE_TENANT)
    @GetMapping("/ledger/export")
    public void exportLedger(
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) LedgerBizType bizType,
            @RequestParam(required = false) SettlementBucket bucket,
            @RequestParam(required = false) String bizNo,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long tenantId = currentTenantId();
        long operatorId = currentOperatorId();
        TenantLedgerListQuery query = new TenantLedgerListQuery(distributorId, bizType, bucket, bizNo,
                timeField, from, to, sortBy, sortDir, 1, CsvExportExecutor.BATCH_SIZE);
        String summary = filterSummary("distributorId", distributorId, "bizType", bizType,
                "bucket", bucket, "bizNo", bizNo, "timeField", timeField, "sortBy", sortBy, "sortDir", sortDir);
        csvExportExecutor.export(
                new ExportRequestContext(tenantId, ExportChannel.TENANT, operatorId,
                        "LEDGER", "settlement-ledger", summary, from, to),
                () -> tenantSettlementQueryService.countLedger(tenantId, query),
                (pageNo, batchSize) -> tenantSettlementQueryService.listLedgerBatch(
                        tenantId, query, pageNo, batchSize),
                List.of("流水ID", "账户ID", "分销商ID", "业务类型", "业务单号", "资金桶",
                        "变动金额（元）", "变动前余额（元）", "变动后余额（元）", "记账时间"),
                TenantSettlementController::toLedgerRow,
                response);
    }

    @SaCheckPermission(value = {"settlement:read", "export:execute"}, mode = SaMode.AND,
            type = IamStpKit.TYPE_TENANT)
    @GetMapping("/withdrawals/export")
    public void exportWithdrawals(
            @RequestParam(required = false) Long distributorId,
            @RequestParam(required = false) WithdrawalStatus status,
            @RequestParam(required = false) PayoutChannel payoutChannel,
            @RequestParam(required = false) String withdrawNo,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        long tenantId = currentTenantId();
        long operatorId = currentOperatorId();
        TenantWithdrawalListQuery query = new TenantWithdrawalListQuery(distributorId, status, payoutChannel,
                withdrawNo, timeField, from, to, sortBy, sortDir, 1, CsvExportExecutor.BATCH_SIZE);
        String summary = filterSummary("distributorId", distributorId, "status", status,
                "payoutChannel", payoutChannel, "withdrawNo", withdrawNo, "timeField", timeField,
                "sortBy", sortBy, "sortDir", sortDir);
        csvExportExecutor.export(
                new ExportRequestContext(tenantId, ExportChannel.TENANT, operatorId,
                        "WITHDRAWAL", "withdrawal-requests", summary, from, to),
                () -> tenantSettlementQueryService.countWithdrawals(tenantId, query),
                (pageNo, batchSize) -> tenantSettlementQueryService.listWithdrawalsBatch(
                        tenantId, query, pageNo, batchSize),
                List.of("提现单ID", "提现单号", "分销商ID", "申请金额（元）", "手续费（元）",
                        "实到金额（元）", "打款渠道", "收款信息（脱敏）", "状态", "审核人ID",
                        "审核时间", "打款时间", "终止时间", "驳回/终止原因", "申请时间"),
                TenantSettlementController::toWithdrawalRow,
                response);
    }

    @SaCheckPermission(value = {"settlement:read", "export:execute"}, mode = SaMode.AND,
            type = IamStpKit.TYPE_TENANT)
    @GetMapping("/payouts/export")
    public void exportPayouts(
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
            HttpServletResponse response) {
        long tenantId = currentTenantId();
        long operatorId = currentOperatorId();
        TenantPayoutListQuery query = new TenantPayoutListQuery(payoutNo, withdrawalId, payoutChannel, status,
                channelTradeNo, timeField, from, to, sortBy, sortDir, 1, CsvExportExecutor.BATCH_SIZE);
        String summary = filterSummary("payoutNo", payoutNo, "withdrawalId", withdrawalId,
                "payoutChannel", payoutChannel, "status", status, "channelTradeNo", channelTradeNo,
                "timeField", timeField, "sortBy", sortBy, "sortDir", sortDir);
        csvExportExecutor.export(
                new ExportRequestContext(tenantId, ExportChannel.TENANT, operatorId,
                        "PAYOUT", "payout-orders", summary, from, to),
                () -> tenantSettlementQueryService.countPayouts(tenantId, query),
                (pageNo, batchSize) -> tenantSettlementQueryService.listPayoutsBatch(
                        tenantId, query, pageNo, batchSize),
                List.of("打款单ID", "打款单号", "提现单ID", "尝试次数", "打款渠道", "打款金额（元）",
                        "通道流水号", "状态", "失败错误码", "失败原因", "打款成功时间", "打款失败时间", "发起时间"),
                TenantSettlementController::toPayoutRow,
                response);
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

    private static List<CsvCell> toLedgerRow(LedgerEntryView view) {
        List<CsvCell> row = new ArrayList<>(10);
        row.add(text(view.id()));
        row.add(text(view.accountId()));
        row.add(text(view.distributorId()));
        row.add(text(view.bizType()));
        row.add(text(view.bizNo()));
        row.add(text(view.bucket()));
        row.add(amount(view.deltaAmount()));
        row.add(amount(view.balanceBefore()));
        row.add(amount(view.balanceAfter()));
        row.add(time(view.createdAt()));
        return row;
    }

    private static List<CsvCell> toWithdrawalRow(WithdrawalSummaryView view) {
        List<CsvCell> row = new ArrayList<>(15);
        row.add(text(view.id()));
        row.add(text(view.withdrawNo()));
        row.add(text(view.distributorId()));
        row.add(amount(view.applyAmount()));
        row.add(amount(view.feeAmount()));
        row.add(amount(view.actualAmount()));
        row.add(text(view.payoutChannel()));
        row.add(text(view.payeeInfoMasked()));
        row.add(text(view.status()));
        row.add(text(view.reviewerId()));
        row.add(time(view.reviewedAt()));
        row.add(time(view.paidAt()));
        row.add(time(view.terminatedAt()));
        row.add(text(view.rejectOrTerminateReason()));
        row.add(time(view.createdAt()));
        return row;
    }

    private static List<CsvCell> toPayoutRow(PayoutOrderView view) {
        List<CsvCell> row = new ArrayList<>(13);
        row.add(text(view.id()));
        row.add(text(view.payoutNo()));
        row.add(text(view.withdrawalId()));
        row.add(text(view.attemptNo()));
        row.add(text(view.payoutChannel()));
        row.add(amount(view.amount()));
        row.add(text(view.channelTradeNo()));
        row.add(text(view.status()));
        row.add(text(view.failCode()));
        row.add(text(view.failMessage()));
        row.add(time(view.paidAt()));
        row.add(time(view.failedAt()));
        row.add(time(view.createdAt()));
        return row;
    }

    private static CsvCell text(Object value) {
        return CsvCell.text(value == null ? "" : String.valueOf(value));
    }

    private static CsvCell amount(long cents) {
        return CsvCell.number(ExportFormatters.formatYuan(cents));
    }

    private static CsvCell time(LocalDateTime value) {
        return CsvCell.text(ExportFormatters.formatDateTime(value));
    }

    private static String filterSummary(Object... pairs) {
        StringBuilder summary = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            if (value == null) {
                continue;
            }
            if (!summary.isEmpty()) {
                summary.append(',');
            }
            summary.append(pairs[i]).append('=').append(value);
        }
        return summary.toString();
    }

    private static long currentTenantId() {
        return TenantContext.requireTenantId();
    }

    private static long currentOperatorId() {
        return IamStpKit.TENANT.getLoginIdAsLong();
    }
}
