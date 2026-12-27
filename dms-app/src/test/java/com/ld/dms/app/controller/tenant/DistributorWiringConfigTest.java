package com.ld.dms.app.controller.tenant;

import com.ld.dms.app.config.DistributorWiringConfig;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.money.Money;
import com.ld.dms.distributor.api.DistributorTerminationGuard;
import com.ld.dms.settlement.api.SettlementAccountFacade;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributorWiringConfigTest {

    @SuppressWarnings("unchecked")
    private static DistributorTerminationGuard guard(SettlementAccountFacade facade) {
        ObjectProvider<SettlementAccountFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(facade);
        return new DistributorWiringConfig().distributorTerminationGuard(provider);
    }

    @Test
    void rejectsWhenArrearsAndNotConfirmed() {
        SettlementAccountFacade facade = mock(SettlementAccountFacade.class);
        when(facade.hasArrears(1L, 2001L)).thenReturn(true);

        assertThatThrownBy(() -> guard(facade).checkCanTerminate(1L, 2001L, false))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(ex.getMessage())
                            .isEqualTo("分销商存在未结余额或待抵扣欠款，请先结清或确认人工核销");
                });
        verify(facade, never()).withdrawableAmount(1L, 2001L);
    }

    @Test
    void rejectsWhenWithdrawableBalancePositiveAndNotConfirmed() {
        SettlementAccountFacade facade = mock(SettlementAccountFacade.class);
        when(facade.hasArrears(1L, 2001L)).thenReturn(false);
        when(facade.withdrawableAmount(1L, 2001L)).thenReturn(Money.ofCents(100));

        assertThatThrownBy(() -> guard(facade).checkCanTerminate(1L, 2001L, false))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(ex.getMessage())
                            .isEqualTo("分销商存在未结余额或待抵扣欠款，请先结清或确认人工核销");
                });
    }

    @Test
    void allowsWhenNoArrearsAndZeroWithdrawableBalance() {
        SettlementAccountFacade facade = mock(SettlementAccountFacade.class);
        when(facade.hasArrears(1L, 2001L)).thenReturn(false);
        when(facade.withdrawableAmount(1L, 2001L)).thenReturn(Money.ZERO);

        assertThatCode(() -> guard(facade).checkCanTerminate(1L, 2001L, false))
                .doesNotThrowAnyException();
    }

    @Test
    void allowsWithForceClearanceEvenWhenArrears() {
        SettlementAccountFacade facade = mock(SettlementAccountFacade.class);
        when(facade.hasArrears(1L, 2001L)).thenReturn(true);

        assertThatCode(() -> guard(facade).checkCanTerminate(1L, 2001L, true))
                .doesNotThrowAnyException();
        verify(facade, never()).hasArrears(1L, 2001L);
        verify(facade, never()).withdrawableAmount(1L, 2001L);
    }

    @Test
    void failsClosedWhenSettlementFacadeMissingAndNotConfirmed() {
        assertThatThrownBy(() -> guard(null).checkCanTerminate(1L, 2001L, false))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void allowsWhenSettlementFacadeMissingButForceConfirmed() {
        assertThatCode(() -> guard(null).checkCanTerminate(1L, 2001L, true))
                .doesNotThrowAnyException();
    }
}
