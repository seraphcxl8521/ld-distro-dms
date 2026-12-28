package com.ld.dms.app.scheduler;

import com.ld.dms.settlement.application.payout.PayoutExecutionService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PayoutQuerySchedulerTest {

    @Test
    void emptyBatchReturnsZero() {
        PayoutExecutionService service = mock(PayoutExecutionService.class);
        when(service.queryAndReconcileDuePayouts(200)).thenReturn(0);
        PayoutQueryScheduler scheduler = new PayoutQueryScheduler(service, 200, 20);

        Integer processed = scheduler.scanAndReconcileDuePayouts();

        assertThat(processed).isZero();
    }

    @Test
    void stopsEarlyWhenBatchSmallerThanBatchSize() {
        PayoutExecutionService service = mock(PayoutExecutionService.class);
        when(service.queryAndReconcileDuePayouts(2)).thenReturn(2, 1, 1);
        PayoutQueryScheduler scheduler = new PayoutQueryScheduler(service, 2, 20);

        Integer processed = scheduler.scanAndReconcileDuePayouts();

        assertThat(processed).isEqualTo(3);
    }

    @Test
    void stopsAtMaxRoundsLimit() {
        PayoutExecutionService service = mock(PayoutExecutionService.class);
        when(service.queryAndReconcileDuePayouts(2)).thenReturn(2);
        PayoutQueryScheduler scheduler = new PayoutQueryScheduler(service, 2, 3);

        Integer processed = scheduler.scanAndReconcileDuePayouts();

        assertThat(processed).isEqualTo(6);
    }

    @Test
    void batchSizeIsTruncatedToHardLimit() {
        PayoutExecutionService service = mock(PayoutExecutionService.class);
        when(service.queryAndReconcileDuePayouts(200)).thenReturn(0);
        PayoutQueryScheduler scheduler = new PayoutQueryScheduler(service, 500, 20);

        Integer processed = scheduler.scanAndReconcileDuePayouts();

        assertThat(processed).isZero();
    }

    @Test
    void annotationsAndReturnTypeMatchContract() throws NoSuchMethodException {
        Method method = PayoutQueryScheduler.class.getMethod("scanAndReconcileDuePayouts");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        SchedulerLock lock = method.getAnnotation(SchedulerLock.class);

        assertThat(method.getReturnType()).isEqualTo(Integer.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString()).isEqualTo("${dms.settlement.payout-query-delay-ms:60000}");
        assertThat(scheduled.initialDelayString())
                .isEqualTo("${dms.settlement.payout-query-initial-delay-ms:30000}");
        assertThat(lock).isNotNull();
        assertThat(lock.name()).isEqualTo("dms:settlement:payout-query-scan");
        assertThat(lock.lockAtMostFor()).isEqualTo("PT5M");
        assertThat(lock.lockAtLeastFor()).isEqualTo("PT5S");
    }
}
