package com.ld.dms.app.controller.tenant;

import com.ld.dms.app.config.DistributorWiringConfig;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.distributor.api.DistributorTerminationGuard;
import com.ld.dms.settlement.api.SettlementAccountFacade;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DistributorWiringConfigTest {

    private static final String UNSETTLED_MESSAGE = "分销商存在未结余额或待抵扣欠款，请先结清或确认人工核销";

    @SuppressWarnings("unchecked")
    private static DistributorTerminationGuard guard(SettlementAccountFacade facade) {
        ObjectProvider<SettlementAccountFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(facade);
        return new DistributorWiringConfig().distributorTerminationGuard(provider);
    }

    private static SettlementAccountFacade facadeWithSnapshot(long frozen, long withdrawable,
                                                              long pending, long arrears) {
        SettlementAccountFacade facade = mock(SettlementAccountFacade.class);
        when(facade.getAccountSnapshot(1L, 2001L)).thenReturn(new SettlementAccountSnapshot(
                1L, 2001L, frozen, withdrawable, pending, arrears, "NORMAL"));
        return facade;
    }

    @Test
    void rejectsWhenFrozenBalancePositiveAndNotConfirmed() {
        assertThatThrownBy(() -> guard(facadeWithSnapshot(100L, 0L, 0L, 0L)).checkCanTerminate(1L, 2001L, false))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(ex.getMessage()).isEqualTo(UNSETTLED_MESSAGE);
                });
    }

    @Test
    void rejectsWhenWithdrawableBalancePositiveAndNotConfirmed() {
        assertThatThrownBy(() -> guard(facadeWithSnapshot(0L, 100L, 0L, 0L)).checkCanTerminate(1L, 2001L, false))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(ex.getMessage()).isEqualTo(UNSETTLED_MESSAGE);
                });
    }

    @Test
    void rejectsWhenArrearsPositiveAndNotConfirmed() {
        assertThatThrownBy(() -> guard(facadeWithSnapshot(0L, 0L, 0L, 100L)).checkCanTerminate(1L, 2001L, false))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(ex.getMessage()).isEqualTo(UNSETTLED_MESSAGE);
                });
    }

    @Test
    void rejectsPendingWithdrawEvenWhenForceClearanceConfirmed() {
        assertThatThrownBy(() -> guard(facadeWithSnapshot(0L, 0L, 50L, 0L)).checkCanTerminate(1L, 2001L, true))
                .isInstanceOfSatisfying(BusinessException.class, ex ->
                        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED));
        assertThatThrownBy(() -> guard(facadeWithSnapshot(0L, 0L, 50L, 0L)).checkCanTerminate(1L, 2001L, false))
                .isInstanceOfSatisfying(BusinessException.class, ex ->
                        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED));
    }

    @Test
    void allowsWhenAllBucketsZero() {
        assertThatCode(() -> guard(facadeWithSnapshot(0L, 0L, 0L, 0L)).checkCanTerminate(1L, 2001L, false))
                .doesNotThrowAnyException();
    }

    @Test
    void allowsWithForceClearanceWhenNoPendingWithdraw() {
        assertThatCode(() -> guard(facadeWithSnapshot(100L, 200L, 0L, 300L)).checkCanTerminate(1L, 2001L, true))
                .doesNotThrowAnyException();
    }

    @Test
    void failsClosedWhenSettlementFacadeMissingAndNotConfirmed() {
        assertThatThrownBy(() -> guard(null).checkCanTerminate(1L, 2001L, false))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(ex.getMessage()).isEqualTo("分销商结算账户未就绪，请确认人工核销后再清退");
                });
    }

    @Test
    void allowsWhenSettlementFacadeMissingButForceConfirmed() {
        assertThatCode(() -> guard(null).checkCanTerminate(1L, 2001L, true))
                .doesNotThrowAnyException();
    }
}
