package com.ld.dms.settlement.application.query;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.settlement.domain.LedgerBizType;
import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.SettlementBucket;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.RecordComponent;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TenantSettlementQueryServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long DISTRIBUTOR_ID = 55L;
    private static final long ACCOUNT_ID = 301L;
    private static final long WITHDRAWAL_ID = 401L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);

    private SettlementAccountMapper settlementAccountMapper;
    private LedgerEntryMapper ledgerEntryMapper;
    private WithdrawalRequestMapper withdrawalRequestMapper;
    private PayoutOrderMapper payoutOrderMapper;
    private TenantSettlementQueryService service;

    @BeforeEach
    void setUp() {
        settlementAccountMapper = mock(SettlementAccountMapper.class);
        ledgerEntryMapper = mock(LedgerEntryMapper.class);
        withdrawalRequestMapper = mock(WithdrawalRequestMapper.class);
        payoutOrderMapper = mock(PayoutOrderMapper.class);
        service = new TenantSettlementQueryService(settlementAccountMapper, ledgerEntryMapper,
                withdrawalRequestMapper, payoutOrderMapper);
    }

    @Test
    void listAccountsRejectsInvalidPagination() {
        assertThatThrownBy(() -> service.listAccounts(TENANT_ID,
                new TenantAccountListQuery(null, null, null, 1, 101)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listAccounts(TENANT_ID,
                new TenantAccountListQuery(null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(settlementAccountMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listAccountsAppliesTenantFiltersAndMapsView() {
        SettlementAccountEntity account = account();
        when(settlementAccountMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<SettlementAccountEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(account));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<SettlementAccountView> page = service.listAccounts(TENANT_ID,
                new TenantAccountListQuery(DISTRIBUTOR_ID, SettlementAccountStatus.FROZEN, true, 2, 10));

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        assertThat(page.items()).hasSize(1);
        SettlementAccountView view = page.items().get(0);
        assertThat(view.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(view.tenantId()).isEqualTo(TENANT_ID);
        assertThat(view.distributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(view.frozenAmount()).isEqualTo(100L);
        assertThat(view.withdrawableAmount()).isEqualTo(200L);
        assertThat(view.pendingWithdrawAmount()).isEqualTo(30L);
        assertThat(view.arrearsAmount()).isEqualTo(40L);
        assertThat(view.status()).isEqualTo(SettlementAccountStatus.FROZEN);
        assertThat(view.updatedAt()).isEqualTo(NOW);

        ArgumentCaptor<Page<SettlementAccountEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<Wrapper<SettlementAccountEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(settlementAccountMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(10);
        QueryWrapper<SettlementAccountEntity> wrapper =
                (QueryWrapper<SettlementAccountEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("distributor_id").contains("status")
                .contains("arrears_amount >")
                .contains("ORDER BY updated_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, DISTRIBUTOR_ID, SettlementAccountStatus.FROZEN, 0);
        verify(settlementAccountMapper, never()).selectCount(any(Wrapper.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listAccountsFiltersHasArrearsFalseAndReturnsEmptyPage() {
        when(settlementAccountMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<SettlementAccountEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        PageResult<SettlementAccountView> page = service.listAccounts(TENANT_ID,
                new TenantAccountListQuery(null, null, false, 1, 20));

        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isZero();
        ArgumentCaptor<Wrapper<SettlementAccountEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(settlementAccountMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<SettlementAccountEntity> wrapper =
                (QueryWrapper<SettlementAccountEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment()).contains("arrears_amount =");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(TENANT_ID, 0);
    }

    @Test
    void getAccountReturnsZeroNormalViewWithoutWritingWhenMissing() {
        when(settlementAccountMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        SettlementAccountView view = service.getAccount(TENANT_ID, DISTRIBUTOR_ID);

        assertThat(view).isEqualTo(new SettlementAccountView(0L, TENANT_ID, DISTRIBUTOR_ID,
                0L, 0L, 0L, 0L, SettlementAccountStatus.NORMAL, null));
        verify(settlementAccountMapper).selectOne(any(Wrapper.class));
        verify(settlementAccountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(settlementAccountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(settlementAccountMapper, never()).delete(any(Wrapper.class));
    }

    @Test
    void getAccountMapsExistingRecord() {
        when(settlementAccountMapper.selectOne(any(Wrapper.class))).thenReturn(account());

        SettlementAccountView view = service.getAccount(TENANT_ID, DISTRIBUTOR_ID);

        assertThat(view.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(view.withdrawableAmount()).isEqualTo(200L);
        assertThat(view.status()).isEqualTo(SettlementAccountStatus.FROZEN);
    }

    @Test
    void listLedgerRejectsInvalidPaginationAndTimeRange() {
        assertThatThrownBy(() -> service.listLedger(TENANT_ID,
                new TenantLedgerListQuery(null, null, null, null, null, null, 1, 101)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listLedger(TENANT_ID,
                new TenantLedgerListQuery(null, null, null, null, NOW, NOW, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listLedger(TENANT_ID,
                new TenantLedgerListQuery(null, null, null, null, TO, FROM, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(ledgerEntryMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listLedgerAppliesFiltersAndHalfOpenRange() {
        LedgerEntryEntity entry = ledgerEntry();
        when(ledgerEntryMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<LedgerEntryEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(entry));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<LedgerEntryView> page = service.listLedger(TENANT_ID,
                new TenantLedgerListQuery(DISTRIBUTOR_ID, LedgerBizType.COMM_SETTLE,
                        SettlementBucket.WITHDRAWABLE, "BIZ-1", FROM, TO, 1, 20));

        assertThat(page.items()).hasSize(1);
        LedgerEntryView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(601L);
        assertThat(view.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(view.distributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(view.bizType()).isEqualTo(LedgerBizType.COMM_SETTLE);
        assertThat(view.bizNo()).isEqualTo("BIZ-1");
        assertThat(view.bucket()).isEqualTo(SettlementBucket.WITHDRAWABLE);
        assertThat(view.deltaAmount()).isEqualTo(100L);
        assertThat(view.balanceBefore()).isEqualTo(0L);
        assertThat(view.balanceAfter()).isEqualTo(100L);
        assertThat(view.createdAt()).isEqualTo(NOW);

        ArgumentCaptor<Wrapper<LedgerEntryEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(ledgerEntryMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<LedgerEntryEntity> wrapper = (QueryWrapper<LedgerEntryEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("distributor_id").contains("biz_type")
                .contains("bucket").contains("biz_no LIKE")
                .contains("created_at >= #{").contains("created_at < #{")
                .contains("ORDER BY created_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, DISTRIBUTOR_ID, LedgerBizType.COMM_SETTLE,
                        SettlementBucket.WITHDRAWABLE, "%BIZ-1%", FROM, TO);
    }

    @Test
    void listWithdrawalsRejectsInvalidPaginationAndTimeRange() {
        assertThatThrownBy(() -> service.listWithdrawals(TENANT_ID,
                new TenantWithdrawalListQuery(null, null, null, null, null, null, 1, 101)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listWithdrawals(TENANT_ID,
                new TenantWithdrawalListQuery(null, null, null, null, TO, FROM, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(withdrawalRequestMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listWithdrawalsAppliesFiltersAndNeverExposesCiphertext() {
        WithdrawalRequestEntity withdrawal = withdrawal(DISTRIBUTOR_ID);
        when(withdrawalRequestMapper.selectPage(any(Page.class), any(Wrapper.class)))
                .thenAnswer(invocation -> {
                    Page<WithdrawalRequestEntity> pageArg = invocation.getArgument(0);
                    pageArg.setRecords(List.of(withdrawal));
                    pageArg.setTotal(1L);
                    return pageArg;
                });

        PageResult<WithdrawalSummaryView> page = service.listWithdrawals(TENANT_ID,
                new TenantWithdrawalListQuery(DISTRIBUTOR_ID, WithdrawalStatus.PAYING,
                        PayoutChannel.ALIPAY, "WD-", FROM, TO, 1, 20));

        assertThat(page.items()).hasSize(1);
        WithdrawalSummaryView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(WITHDRAWAL_ID);
        assertThat(view.withdrawNo()).isEqualTo("WD-401");
        assertThat(view.distributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(view.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(view.applyAmount()).isEqualTo(1000L);
        assertThat(view.feeAmount()).isEqualTo(10L);
        assertThat(view.actualAmount()).isEqualTo(990L);
        assertThat(view.payoutChannel()).isEqualTo(PayoutChannel.ALIPAY);
        assertThat(view.payeeInfoMasked()).isEqualTo("alice***@example.com");
        assertThat(view.status()).isEqualTo(WithdrawalStatus.PAYING);
        assertThat(view.reviewerId()).isEqualTo(88L);
        assertThat(view.reviewedAt()).isEqualTo(NOW);
        assertThat(view.paidAt()).isEqualTo(NOW);
        assertThat(view.terminatedAt()).isEqualTo(NOW);
        assertThat(view.rejectOrTerminateReason()).isNull();
        assertThat(view.createdAt()).isEqualTo(FROM);
        assertThat(view.updatedAt()).isEqualTo(NOW);
        assertThat(componentNames(WithdrawalSummaryView.class))
                .doesNotContain("payeeInfoEncrypted", "payeeInfo")
                .contains("payeeInfoMasked");
        assertThat(componentNames(WithdrawalDetailView.class)).contains("payoutAttempts");

        ArgumentCaptor<Wrapper<WithdrawalRequestEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(withdrawalRequestMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<WithdrawalRequestEntity> wrapper =
                (QueryWrapper<WithdrawalRequestEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("distributor_id").contains("status")
                .contains("payout_channel").contains("withdraw_no LIKE")
                .contains("created_at >= #{").contains("created_at < #{");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, DISTRIBUTOR_ID, WithdrawalStatus.PAYING,
                        PayoutChannel.ALIPAY, "%WD-%", FROM, TO);
    }

    @Test
    void getWithdrawalDetailThrowsNotFoundWhenMissing() {
        when(withdrawalRequestMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.getWithdrawalDetail(TENANT_ID, WITHDRAWAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verifyNoInteractions(payoutOrderMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getWithdrawalDetailLoadsPayoutAttemptsOrderedByAttemptNoWithoutCiphertext() {
        WithdrawalRequestEntity withdrawal = withdrawal(DISTRIBUTOR_ID);
        PayoutOrderEntity first = payoutOrder(701L, 1, PayoutOrderStatus.PAY_FAILED);
        PayoutOrderEntity second = payoutOrder(702L, 2, PayoutOrderStatus.PAID);
        when(withdrawalRequestMapper.selectOne(any(Wrapper.class))).thenReturn(withdrawal);
        when(payoutOrderMapper.selectList(any(Wrapper.class))).thenReturn(List.of(first, second));

        WithdrawalDetailView detail = service.getWithdrawalDetail(TENANT_ID, WITHDRAWAL_ID);

        assertThat(detail.withdrawal().id()).isEqualTo(WITHDRAWAL_ID);
        assertThat(detail.withdrawal().payeeInfoMasked()).isEqualTo("alice***@example.com");
        assertThat(detail.payoutAttempts()).hasSize(2);
        assertThat(detail.payoutAttempts().get(0).id()).isEqualTo(701L);
        assertThat(detail.payoutAttempts().get(0).attemptNo()).isEqualTo(1);
        assertThat(detail.payoutAttempts().get(0).status()).isEqualTo(PayoutOrderStatus.PAY_FAILED);
        assertThat(detail.payoutAttempts().get(0).failCode()).isEqualTo("CHANNEL_ERROR");
        assertThat(detail.payoutAttempts().get(0).failedAt()).isEqualTo(NOW);
        assertThat(detail.payoutAttempts().get(1).id()).isEqualTo(702L);
        assertThat(detail.payoutAttempts().get(1).attemptNo()).isEqualTo(2);
        assertThat(detail.payoutAttempts().get(1).channelTradeNo()).isEqualTo("TRADE-702");
        assertThat(detail.payoutAttempts().get(1).paidAt()).isEqualTo(NOW);

        ArgumentCaptor<Wrapper<PayoutOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(payoutOrderMapper).selectList(wrapperCaptor.capture());
        QueryWrapper<PayoutOrderEntity> wrapper =
                (QueryWrapper<PayoutOrderEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("withdrawal_id")
                .contains("ORDER BY attempt_no ASC,id ASC");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(TENANT_ID, WITHDRAWAL_ID);

        Set<String> exposedFields = Arrays.stream(WithdrawalDetailView.class.getRecordComponents())
                .flatMap(c -> c.getType() == WithdrawalSummaryView.class
                        ? Arrays.stream(WithdrawalSummaryView.class.getRecordComponents()).map(RecordComponent::getName)
                        : java.util.stream.Stream.of(c.getName()))
                .collect(Collectors.toSet());
        assertThat(exposedFields).contains("payeeInfoMasked").doesNotContain("payeeInfoEncrypted");
        assertThat(Arrays.stream(PayoutOrderView.class.getRecordComponents())
                .map(RecordComponent::getName).toList())
                .doesNotContain("payeeInfoEncrypted", "payeeInfoMasked")
                .contains("paidAt", "failedAt");
        assertThat(componentNames(WithdrawalSummaryView.class)).contains("paidAt", "terminatedAt");
    }

    private static List<String> componentNames(Class<?> type) {
        return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    private static SettlementAccountEntity account() {
        SettlementAccountEntity entity = new SettlementAccountEntity();
        entity.setId(ACCOUNT_ID);
        entity.setTenantId(TENANT_ID);
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setFrozenAmount(100L);
        entity.setWithdrawableAmount(200L);
        entity.setPendingWithdrawAmount(30L);
        entity.setArrearsAmount(40L);
        entity.setStatus(SettlementAccountStatus.FROZEN);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private static LedgerEntryEntity ledgerEntry() {
        LedgerEntryEntity entity = new LedgerEntryEntity();
        entity.setId(601L);
        entity.setTenantId(TENANT_ID);
        entity.setAccountId(ACCOUNT_ID);
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setBizType(LedgerBizType.COMM_SETTLE);
        entity.setBizNo("BIZ-1");
        entity.setBucket(SettlementBucket.WITHDRAWABLE);
        entity.setDeltaAmount(100L);
        entity.setBalanceBefore(0L);
        entity.setBalanceAfter(100L);
        entity.setCreatedAt(NOW);
        return entity;
    }

    private static WithdrawalRequestEntity withdrawal(long distributorId) {
        WithdrawalRequestEntity entity = new WithdrawalRequestEntity();
        entity.setId(WITHDRAWAL_ID);
        entity.setTenantId(TENANT_ID);
        entity.setWithdrawNo("WD-401");
        entity.setDistributorId(distributorId);
        entity.setAccountId(ACCOUNT_ID);
        entity.setApplyAmount(1000L);
        entity.setFeeAmount(10L);
        entity.setActualAmount(990L);
        entity.setPayoutChannel(PayoutChannel.ALIPAY);
        entity.setPayeeInfoEncrypted("CIPHERTEXT-MUST-NOT-LEAK");
        entity.setPayeeInfoMasked("alice***@example.com");
        entity.setStatus(WithdrawalStatus.PAYING);
        entity.setReviewerId(88L);
        entity.setReviewedAt(NOW);
        entity.setPaidAt(NOW);
        entity.setTerminatedAt(NOW);
        entity.setCreatedAt(FROM);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private static PayoutOrderEntity payoutOrder(long id, int attemptNo, PayoutOrderStatus status) {
        PayoutOrderEntity entity = new PayoutOrderEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setPayoutNo("PO-" + id);
        entity.setWithdrawalId(WITHDRAWAL_ID);
        entity.setAttemptNo(attemptNo);
        entity.setPayoutChannel(PayoutChannel.ALIPAY);
        entity.setAmount(990L);
        entity.setChannelTradeNo(status == PayoutOrderStatus.PAID ? "TRADE-" + id : null);
        entity.setStatus(status);
        entity.setFailCode(status == PayoutOrderStatus.PAY_FAILED ? "CHANNEL_ERROR" : null);
        entity.setFailMessage(status == PayoutOrderStatus.PAY_FAILED ? "通道失败" : null);
        entity.setPaidAt(status == PayoutOrderStatus.PAID ? NOW : null);
        entity.setFailedAt(status == PayoutOrderStatus.PAY_FAILED ? NOW : null);
        entity.setCreatedAt(NOW);
        return entity;
    }
}
