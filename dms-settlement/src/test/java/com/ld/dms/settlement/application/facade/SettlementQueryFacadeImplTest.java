package com.ld.dms.settlement.application.facade;

import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.settlement.api.SettlementOverviewStats;
import com.ld.dms.settlement.application.query.PayoutOrderView;
import com.ld.dms.settlement.application.query.SettlementAccountView;
import com.ld.dms.settlement.application.query.TenantAccountListQuery;
import com.ld.dms.settlement.application.query.TenantPayoutListQuery;
import com.ld.dms.settlement.application.query.TenantSettlementQueryService;
import com.ld.dms.settlement.application.query.TenantWithdrawalListQuery;
import com.ld.dms.settlement.application.query.WithdrawalSummaryView;
import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import com.ld.dms.settlement.domain.PayoutOrderStatus;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import com.ld.dms.settlement.domain.WithdrawalStatus;
import com.ld.dms.settlement.infrastructure.mapper.LedgerEntryMapper;
import com.ld.dms.settlement.infrastructure.mapper.PayoutOrderMapper;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import com.ld.dms.settlement.infrastructure.mapper.WithdrawalRequestMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.RecordComponent;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SettlementQueryFacadeImplTest {

    private static final long TENANT_ID = 42L;
    private static final long OTHER_TENANT_ID = 9L;
    private static final long DISTRIBUTOR_ID = 7L;
    private static final long ACCOUNT_ID = 301L;
    private static final long WITHDRAWAL_ID = 401L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 10, 0, 0);
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);

    private SettlementAccountMapper settlementAccountMapper;
    private WithdrawalRequestMapper withdrawalRequestMapper;
    private PayoutOrderMapper payoutOrderMapper;
    private SettlementQueryFacadeImpl facade;

    @BeforeEach
    void setUp() {
        settlementAccountMapper = mock(SettlementAccountMapper.class);
        withdrawalRequestMapper = mock(WithdrawalRequestMapper.class);
        payoutOrderMapper = mock(PayoutOrderMapper.class);
        TenantSettlementQueryService queryService = new TenantSettlementQueryService(
                settlementAccountMapper, mock(LedgerEntryMapper.class),
                withdrawalRequestMapper, payoutOrderMapper);
        facade = new SettlementQueryFacadeImpl(queryService);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void pageAccountsRejectsInvalidPageAndTenantWithoutQuerying() {
        assertThatThrownBy(() -> facade.pageAccounts(TENANT_ID,
                new TenantAccountListQuery(null, null, null, 1, 51)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.pageAccounts(TENANT_ID,
                new TenantAccountListQuery(null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.pageAccounts(0L,
                new TenantAccountListQuery(null, null, null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(settlementAccountMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageAccountsReturnsFourBucketsAndRestoresTenantContext() {
        AtomicLong capturedTenant = new AtomicLong();
        when(settlementAccountMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            capturedTenant.set(TenantContext.getTenantId());
            Page<SettlementAccountEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(account()));
            pageArg.setTotal(1L);
            return pageArg;
        });
        TenantContext.setTenantId(OTHER_TENANT_ID);

        PageResult<SettlementAccountView> page = facade.pageAccounts(TENANT_ID,
                new TenantAccountListQuery(DISTRIBUTOR_ID, SettlementAccountStatus.FROZEN, true, 1, 50));

        assertThat(capturedTenant.get()).isEqualTo(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isEqualTo(OTHER_TENANT_ID);
        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageSize()).isEqualTo(50);
        SettlementAccountView view = page.items().get(0);
        assertThat(view.frozenAmount()).isEqualTo(100L);
        assertThat(view.withdrawableAmount()).isEqualTo(200L);
        assertThat(view.pendingWithdrawAmount()).isEqualTo(30L);
        assertThat(view.arrearsAmount()).isEqualTo(40L);
        assertThat(view.status()).isEqualTo(SettlementAccountStatus.FROZEN);
        ArgumentCaptor<Wrapper<SettlementAccountEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(settlementAccountMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("arrears_amount >").contains("ORDER BY updated_at DESC,id DESC");
        verify(settlementAccountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(settlementAccountMapper, never()).updateById(any(SettlementAccountEntity.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageWithdrawalsReturnsMaskedPayeeOnlyAndNeverExposesCiphertext() {
        AtomicLong capturedTenant = new AtomicLong();
        when(withdrawalRequestMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            capturedTenant.set(TenantContext.getTenantId());
            Page<WithdrawalRequestEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(withdrawal()));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<WithdrawalSummaryView> page = facade.pageWithdrawals(TENANT_ID,
                new TenantWithdrawalListQuery(DISTRIBUTOR_ID, WithdrawalStatus.PENDING_REVIEW,
                        PayoutChannel.ALIPAY, "WD-", null, FROM, TO, null, null, 2, 50));

        assertThat(capturedTenant.get()).isEqualTo(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(page.pageSize()).isEqualTo(50);
        WithdrawalSummaryView view = page.items().get(0);
        assertThat(view.payeeInfoMasked()).isEqualTo("alice***@example.com");
        assertThat(view.status()).isEqualTo(WithdrawalStatus.PAYING);

        Set<String> exposedFields = Arrays.stream(WithdrawalSummaryView.class.getRecordComponents())
                .map(RecordComponent::getName)
                .collect(Collectors.toSet());
        assertThat(exposedFields).contains("payeeInfoMasked")
                .doesNotContain("payeeInfoEncrypted", "payeeInfoPlaintext");
        assertThat(Arrays.stream(PayoutOrderView.class.getRecordComponents())
                .map(RecordComponent::getName).toList())
                .doesNotContain("payeeInfoEncrypted", "payeeInfoMasked", "payeeInfoPlaintext");

        ArgumentCaptor<Wrapper<WithdrawalRequestEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(withdrawalRequestMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("distributor_id").contains("status");
        assertThat(((AbstractWrapper<?, ?, ?>) wrapperCaptor.getValue()).getParamNameValuePairs().values())
                .contains(TENANT_ID, DISTRIBUTOR_ID, WithdrawalStatus.PENDING_REVIEW, PayoutChannel.ALIPAY)
                .doesNotContain("CIPHERTEXT-MUST-NOT-LEAK");
    }

    @Test
    @SuppressWarnings("unchecked")
    void pagePayoutsFocusesFailedAndPayingStatuses() {
        when(payoutOrderMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<PayoutOrderEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(payoutOrder(701L, PayoutOrderStatus.PAY_FAILED)));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<PayoutOrderView> page = facade.pagePayouts(TENANT_ID,
                new TenantPayoutListQuery(null, null, null, PayoutOrderStatus.PAY_FAILED,
                        null, null, null, null, null, null, 1, 50));

        assertThat(page.items()).hasSize(1);
        PayoutOrderView view = page.items().get(0);
        assertThat(view.status()).isEqualTo(PayoutOrderStatus.PAY_FAILED);
        assertThat(view.failCode()).isEqualTo("CHANNEL_ERROR");
        assertThat(view.failedAt()).isEqualTo(NOW);

        ArgumentCaptor<Wrapper<PayoutOrderEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(payoutOrderMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment()).contains("tenant_id").contains("status");
        assertThat(((AbstractWrapper<?, ?, ?>) wrapperCaptor.getValue()).getParamNameValuePairs().values())
                .contains(TENANT_ID, PayoutOrderStatus.PAY_FAILED);
        assertThatThrownBy(() -> facade.pagePayouts(TENANT_ID,
                new TenantPayoutListQuery(null, null, null, null, null, null, null, null, null, null, 1, 51)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getOverviewStatsCountsArrearsPendingWithdrawFailedAndStuckPayingPayouts() {
        when(settlementAccountMapper.selectCount(any(Wrapper.class))).thenReturn(3L);
        when(withdrawalRequestMapper.selectCount(any(Wrapper.class))).thenReturn(2L);
        when(payoutOrderMapper.selectCount(any(Wrapper.class))).thenReturn(1L, 5L);
        TenantContext.setTenantId(OTHER_TENANT_ID);

        SettlementOverviewStats stats = facade.getOverviewStats(TENANT_ID);

        assertThat(stats).isEqualTo(new SettlementOverviewStats(3L, 2L, 1L, 5L));
        assertThat(TenantContext.getTenantId()).isEqualTo(OTHER_TENANT_ID);

        ArgumentCaptor<Wrapper<SettlementAccountEntity>> accountCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(settlementAccountMapper).selectCount(accountCaptor.capture());
        assertThat(accountCaptor.getValue().getSqlSegment()).contains("tenant_id").contains("arrears_amount >");
        assertThat(((AbstractWrapper<?, ?, ?>) accountCaptor.getValue()).getParamNameValuePairs().values()).contains(TENANT_ID, 0);
        assertThat(accountCaptor.getValue().getSqlSegment()).doesNotContain("ORDER BY");

        ArgumentCaptor<Wrapper<WithdrawalRequestEntity>> withdrawalCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(withdrawalRequestMapper).selectCount(withdrawalCaptor.capture());
        AbstractWrapper<?, ?, ?> withdrawalWrapper = (AbstractWrapper<?, ?, ?>) withdrawalCaptor.getValue();
        assertThat(withdrawalWrapper.getSqlSegment()).contains("tenant_id").contains("status");
        assertThat(withdrawalWrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, WithdrawalStatus.PENDING_REVIEW);

        ArgumentCaptor<Wrapper<PayoutOrderEntity>> payoutCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(payoutOrderMapper, times(2)).selectCount(payoutCaptor.capture());
        AbstractWrapper<?, ?, ?> failedPayoutWrapper = (AbstractWrapper<?, ?, ?>) payoutCaptor.getAllValues().get(0);
        AbstractWrapper<?, ?, ?> payingPayoutWrapper = (AbstractWrapper<?, ?, ?>) payoutCaptor.getAllValues().get(1);
        assertThat(failedPayoutWrapper.getSqlSegment()).contains("tenant_id").contains("status");
        assertThat(failedPayoutWrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, PayoutOrderStatus.PAY_FAILED);
        assertThat(payingPayoutWrapper.getSqlSegment()).contains("tenant_id").contains("status");
        assertThat(payingPayoutWrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, PayoutOrderStatus.PAYING);
        verify(settlementAccountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(withdrawalRequestMapper, never()).insert(any(WithdrawalRequestEntity.class));
        verify(payoutOrderMapper, never()).insert(any(PayoutOrderEntity.class));
    }

    @Test
    void getOverviewStatsRejectsNonPositiveTenant() {
        assertThatThrownBy(() -> facade.getOverviewStats(0L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(settlementAccountMapper, withdrawalRequestMapper, payoutOrderMapper);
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

    private static WithdrawalRequestEntity withdrawal() {
        WithdrawalRequestEntity entity = new WithdrawalRequestEntity();
        entity.setId(WITHDRAWAL_ID);
        entity.setTenantId(TENANT_ID);
        entity.setWithdrawNo("WD-401");
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setAccountId(ACCOUNT_ID);
        entity.setApplyAmount(1000L);
        entity.setFeeAmount(10L);
        entity.setActualAmount(990L);
        entity.setPayoutChannel(PayoutChannel.ALIPAY);
        entity.setPayeeInfoEncrypted("CIPHERTEXT-MUST-NOT-LEAK");
        entity.setPayeeInfoMasked("alice***@example.com");
        entity.setStatus(WithdrawalStatus.PAYING);
        entity.setCreatedAt(FROM);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private static PayoutOrderEntity payoutOrder(long id, PayoutOrderStatus status) {
        PayoutOrderEntity entity = new PayoutOrderEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setPayoutNo("PO-" + id);
        entity.setWithdrawalId(WITHDRAWAL_ID);
        entity.setAttemptNo(1);
        entity.setPayoutChannel(PayoutChannel.ALIPAY);
        entity.setAmount(990L);
        entity.setStatus(status);
        entity.setFailCode("CHANNEL_ERROR");
        entity.setFailMessage("通道失败");
        entity.setFailedAt(NOW);
        entity.setCreatedAt(NOW);
        return entity;
    }
}
