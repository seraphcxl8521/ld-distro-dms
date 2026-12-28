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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DistributorSettlementQueryServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long MY_DISTRIBUTOR_ID = 55L;
    private static final long OTHER_DISTRIBUTOR_ID = 66L;
    private static final long ACCOUNT_ID = 301L;
    private static final long WITHDRAWAL_ID = 401L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);

    private SettlementAccountMapper settlementAccountMapper;
    private LedgerEntryMapper ledgerEntryMapper;
    private WithdrawalRequestMapper withdrawalRequestMapper;
    private PayoutOrderMapper payoutOrderMapper;
    private DistributorSettlementQueryService service;

    @BeforeEach
    void setUp() {
        settlementAccountMapper = mock(SettlementAccountMapper.class);
        ledgerEntryMapper = mock(LedgerEntryMapper.class);
        withdrawalRequestMapper = mock(WithdrawalRequestMapper.class);
        payoutOrderMapper = mock(PayoutOrderMapper.class);
        service = new DistributorSettlementQueryService(settlementAccountMapper, ledgerEntryMapper,
                withdrawalRequestMapper, payoutOrderMapper);
    }

    @Test
    void getMyAccountReturnsZeroNormalViewWithoutWritingWhenMissing() {
        when(settlementAccountMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        SettlementAccountView view = service.getMyAccount(TENANT_ID, MY_DISTRIBUTOR_ID);

        assertThat(view).isEqualTo(new SettlementAccountView(0L, TENANT_ID, MY_DISTRIBUTOR_ID,
                0L, 0L, 0L, 0L, SettlementAccountStatus.NORMAL, null));
        verify(settlementAccountMapper).selectOne(any(Wrapper.class));
        verify(settlementAccountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(settlementAccountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(settlementAccountMapper, never()).delete(any(Wrapper.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getMyAccountBindsTenantAndDistributorAndMapsExistingRecord() {
        when(settlementAccountMapper.selectOne(any(Wrapper.class))).thenReturn(account());

        SettlementAccountView view = service.getMyAccount(TENANT_ID, MY_DISTRIBUTOR_ID);

        assertThat(view.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.withdrawableAmount()).isEqualTo(200L);
        assertThat(view.status()).isEqualTo(SettlementAccountStatus.NORMAL);

        ArgumentCaptor<Wrapper<SettlementAccountEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(settlementAccountMapper).selectOne(captor.capture());
        QueryWrapper<SettlementAccountEntity> wrapper =
                (QueryWrapper<SettlementAccountEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("distributor_id");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(TENANT_ID, MY_DISTRIBUTOR_ID);
    }

    @Test
    void listMyLedgerRejectsInvalidPaginationAndTimeRange() {
        assertThatThrownBy(() -> service.listMyLedger(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorLedgerListQuery(null, null, null, null, 1, 101)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listMyLedger(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorLedgerListQuery(null, null, TO, FROM, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listMyLedger(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorLedgerListQuery(null, null, NOW, NOW, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(ledgerEntryMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listMyLedgerStronglyBindsDistributorAndAppliesHalfOpenRange() {
        LedgerEntryEntity entry = ledgerEntry();
        when(ledgerEntryMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<LedgerEntryEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(entry));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<LedgerEntryView> page = service.listMyLedger(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorLedgerListQuery(LedgerBizType.COMM_FREEZE, SettlementBucket.FROZEN,
                        FROM, TO, 1, 20));

        assertThat(page.items()).hasSize(1);
        LedgerEntryView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(601L);
        assertThat(view.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.bizType()).isEqualTo(LedgerBizType.COMM_FREEZE);
        assertThat(view.bucket()).isEqualTo(SettlementBucket.FROZEN);
        assertThat(view.deltaAmount()).isEqualTo(-100L);
        assertThat(view.createdAt()).isEqualTo(NOW);

        ArgumentCaptor<Wrapper<LedgerEntryEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(ledgerEntryMapper).selectPage(any(Page.class), captor.capture());
        QueryWrapper<LedgerEntryEntity> wrapper = (QueryWrapper<LedgerEntryEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("distributor_id")
                .contains("biz_type").contains("bucket")
                .contains("created_at >= #{").contains("created_at < #{")
                .contains("ORDER BY created_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID, LedgerBizType.COMM_FREEZE,
                        SettlementBucket.FROZEN, FROM, TO)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);
    }

    @Test
    void listMyWithdrawalsRejectsInvalidPaginationAndTimeRange() {
        assertThatThrownBy(() -> service.listMyWithdrawals(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorWithdrawalListQuery(null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listMyWithdrawals(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorWithdrawalListQuery(null, null, null, 1, 101)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.listMyWithdrawals(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorWithdrawalListQuery(null, NOW, NOW, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(withdrawalRequestMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listMyWithdrawalsStronglyBindsDistributorAndNeverExposesCiphertext() {
        WithdrawalRequestEntity withdrawal = withdrawal(MY_DISTRIBUTOR_ID);
        when(withdrawalRequestMapper.selectPage(any(Page.class), any(Wrapper.class)))
                .thenAnswer(invocation -> {
                    Page<WithdrawalRequestEntity> pageArg = invocation.getArgument(0);
                    pageArg.setRecords(List.of(withdrawal));
                    pageArg.setTotal(1L);
                    return pageArg;
                });

        PageResult<WithdrawalSummaryView> page = service.listMyWithdrawals(TENANT_ID, MY_DISTRIBUTOR_ID,
                new DistributorWithdrawalListQuery(WithdrawalStatus.APPROVED, FROM, TO, 1, 20));

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.items()).hasSize(1);
        WithdrawalSummaryView view = page.items().get(0);
        assertThat(view.id()).isEqualTo(WITHDRAWAL_ID);
        assertThat(view.distributorId()).isEqualTo(MY_DISTRIBUTOR_ID);
        assertThat(view.payeeInfoMasked()).isEqualTo("alice***@example.com");
        assertThat(view.status()).isEqualTo(WithdrawalStatus.APPROVED);
        assertThat(Arrays.stream(WithdrawalSummaryView.class.getRecordComponents())
                .map(RecordComponent::getName).toList())
                .contains("payeeInfoMasked")
                .doesNotContain("payeeInfoEncrypted", "payeeInfo");

        ArgumentCaptor<Wrapper<WithdrawalRequestEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(withdrawalRequestMapper).selectPage(any(Page.class), captor.capture());
        QueryWrapper<WithdrawalRequestEntity> wrapper =
                (QueryWrapper<WithdrawalRequestEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("distributor_id").contains("status")
                .contains("created_at >= #{").contains("created_at < #{");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID, WithdrawalStatus.APPROVED, FROM, TO)
                .doesNotContain(OTHER_DISTRIBUTOR_ID);
    }

    @Test
    void getMyWithdrawalDetailThrowsNotFoundForOtherDistributorsWithdrawal() {
        when(withdrawalRequestMapper.selectOne(any(Wrapper.class)))
                .thenReturn(withdrawal(OTHER_DISTRIBUTOR_ID));

        assertThatThrownBy(() -> service.getMyWithdrawalDetail(TENANT_ID, MY_DISTRIBUTOR_ID, WITHDRAWAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verifyNoInteractions(payoutOrderMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getMyWithdrawalDetailBindsDistributorAndThrowsNotFoundWhenMissing() {
        when(withdrawalRequestMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThatThrownBy(() -> service.getMyWithdrawalDetail(TENANT_ID, MY_DISTRIBUTOR_ID, WITHDRAWAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verifyNoInteractions(payoutOrderMapper);

        ArgumentCaptor<Wrapper<WithdrawalRequestEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(withdrawalRequestMapper).selectOne(captor.capture());
        QueryWrapper<WithdrawalRequestEntity> wrapper =
                (QueryWrapper<WithdrawalRequestEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("distributor_id").contains("id");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, MY_DISTRIBUTOR_ID, WITHDRAWAL_ID);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getMyWithdrawalDetailLoadsPayoutAttemptsOrderedByAttemptNoWithoutCiphertext() {
        when(withdrawalRequestMapper.selectOne(any(Wrapper.class))).thenReturn(withdrawal(MY_DISTRIBUTOR_ID));
        when(payoutOrderMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(payoutOrder(701L, 1, PayoutOrderStatus.PAY_FAILED),
                        payoutOrder(702L, 2, PayoutOrderStatus.PAID)));

        WithdrawalDetailView detail = service.getMyWithdrawalDetail(TENANT_ID, MY_DISTRIBUTOR_ID, WITHDRAWAL_ID);

        assertThat(detail.withdrawal().id()).isEqualTo(WITHDRAWAL_ID);
        assertThat(detail.withdrawal().payeeInfoMasked()).isEqualTo("alice***@example.com");
        assertThat(detail.payoutAttempts()).hasSize(2);
        assertThat(detail.payoutAttempts()).extracting(PayoutOrderView::attemptNo).containsExactly(1, 2);
        assertThat(detail.payoutAttempts().get(0).status()).isEqualTo(PayoutOrderStatus.PAY_FAILED);
        assertThat(detail.payoutAttempts().get(1).status()).isEqualTo(PayoutOrderStatus.PAID);
        assertThat(detail.payoutAttempts().get(1).paidAt()).isEqualTo(NOW);
        assertThat(detail.payoutAttempts().get(0).failedAt()).isEqualTo(NOW);
        assertThat(detail.withdrawal().paidAt()).isEqualTo(NOW);
        assertThat(detail.withdrawal().terminatedAt()).isEqualTo(NOW);
        assertThat(Arrays.stream(WithdrawalDetailView.class.getRecordComponents())
                .map(RecordComponent::getName).toList())
                .contains("withdrawal", "payoutAttempts");

        ArgumentCaptor<Wrapper<PayoutOrderEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(payoutOrderMapper).selectList(captor.capture());
        QueryWrapper<PayoutOrderEntity> wrapper = (QueryWrapper<PayoutOrderEntity>) captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("withdrawal_id")
                .contains("ORDER BY attempt_no ASC,id ASC");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(TENANT_ID, WITHDRAWAL_ID);
    }

    private static SettlementAccountEntity account() {
        SettlementAccountEntity entity = new SettlementAccountEntity();
        entity.setId(ACCOUNT_ID);
        entity.setTenantId(TENANT_ID);
        entity.setDistributorId(MY_DISTRIBUTOR_ID);
        entity.setFrozenAmount(100L);
        entity.setWithdrawableAmount(200L);
        entity.setPendingWithdrawAmount(30L);
        entity.setArrearsAmount(0L);
        entity.setStatus(SettlementAccountStatus.NORMAL);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private static LedgerEntryEntity ledgerEntry() {
        LedgerEntryEntity entity = new LedgerEntryEntity();
        entity.setId(601L);
        entity.setTenantId(TENANT_ID);
        entity.setAccountId(ACCOUNT_ID);
        entity.setDistributorId(MY_DISTRIBUTOR_ID);
        entity.setBizType(LedgerBizType.COMM_FREEZE);
        entity.setBizNo("BIZ-601");
        entity.setBucket(SettlementBucket.FROZEN);
        entity.setDeltaAmount(-100L);
        entity.setBalanceBefore(100L);
        entity.setBalanceAfter(0L);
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
        entity.setStatus(WithdrawalStatus.APPROVED);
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
