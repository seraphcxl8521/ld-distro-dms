package com.ld.dms.app.controller.distributor;

import com.ld.dms.app.export.CsvExportExecutor;
import com.ld.dms.app.export.ExportRequestContext;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.ExportChannel;
import com.ld.dms.common.export.ExportFormatters;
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
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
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
@RequestMapping("/api/distributor/v1/settlement")
public class DistributorSettlementController {

    private final DistributorSettlementQueryService distributorSettlementQueryService;
    private final WithdrawalRequestService withdrawalRequestService;
    private final PayoutExecutionService payoutExecutionService;
    private final CsvExportExecutor csvExportExecutor;

    public DistributorSettlementController(DistributorSettlementQueryService distributorSettlementQueryService,
                                           WithdrawalRequestService withdrawalRequestService,
                                           PayoutExecutionService payoutExecutionService,
                                           CsvExportExecutor csvExportExecutor) {
        this.distributorSettlementQueryService = distributorSettlementQueryService;
        this.withdrawalRequestService = withdrawalRequestService;
        this.payoutExecutionService = payoutExecutionService;
        this.csvExportExecutor = csvExportExecutor;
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

    @GetMapping("/ledger/export")
    public void exportMyLedger(
            @RequestParam(required = false) LedgerBizType bizType,
            @RequestParam(required = false) SettlementBucket bucket,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        SessionContext session = currentSession();
        DistributorLedgerListQuery query = new DistributorLedgerListQuery(bizType, bucket, timeField,
                from, to, sortBy, sortDir, 1, CsvExportExecutor.BATCH_SIZE);
        String summary = filterSummary("bizType", bizType, "bucket", bucket,
                "timeField", timeField, "sortBy", sortBy, "sortDir", sortDir);
        csvExportExecutor.export(
                new ExportRequestContext(session.tenantId(), ExportChannel.DISTRIBUTOR,
                        session.distributorId(), "LEDGER", "my-ledger", summary, from, to),
                () -> distributorSettlementQueryService.countMyLedger(
                        session.tenantId(), session.distributorId(), query),
                (pageNo, batchSize) -> distributorSettlementQueryService.listMyLedgerBatch(
                        session.tenantId(), session.distributorId(), query, pageNo, batchSize),
                List.of("流水ID", "账户ID", "分销商ID", "业务类型", "业务单号", "资金桶",
                        "变动金额（元）", "变动前余额（元）", "变动后余额（元）", "记账时间"),
                DistributorSettlementController::toLedgerRow,
                response);
    }

    @GetMapping("/withdrawals/export")
    public void exportMyWithdrawals(
            @RequestParam(required = false) WithdrawalStatus status,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            HttpServletResponse response) {
        SessionContext session = currentSession();
        DistributorWithdrawalListQuery query = new DistributorWithdrawalListQuery(status, timeField,
                from, to, sortBy, sortDir, 1, CsvExportExecutor.BATCH_SIZE);
        String summary = filterSummary("status", status, "timeField", timeField,
                "sortBy", sortBy, "sortDir", sortDir);
        csvExportExecutor.export(
                new ExportRequestContext(session.tenantId(), ExportChannel.DISTRIBUTOR,
                        session.distributorId(), "WITHDRAWAL", "my-withdrawals", summary, from, to),
                () -> distributorSettlementQueryService.countMyWithdrawals(
                        session.tenantId(), session.distributorId(), query),
                (pageNo, batchSize) -> distributorSettlementQueryService.listMyWithdrawalsBatch(
                        session.tenantId(), session.distributorId(), query, pageNo, batchSize),
                List.of("提现单ID", "提现单号", "分销商ID", "申请金额（元）", "手续费（元）",
                        "实到金额（元）", "打款渠道", "收款信息（脱敏）", "状态", "审核人ID",
                        "审核时间", "打款时间", "终止时间", "驳回/终止原因", "申请时间"),
                DistributorSettlementController::toWithdrawalRow,
                response);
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
