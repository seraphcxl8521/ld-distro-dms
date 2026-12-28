package com.ld.dms.app.scheduler;

import com.ld.dms.order.application.command.OrderFulfillmentService;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper.SettlementCandidate;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;

class OrderSettlementSchedulerTest {

    @Test
    void emptyBatchReturnsZero() {
        FakeOrderFulfillmentService service = new FakeOrderFulfillmentService((tenantId, orderId) -> true);
        OrderSettlementScheduler scheduler = new OrderSettlementScheduler(service, 200, 20);

        int settled = scheduler.scanAndSettleDueOrders();

        assertThat(settled).isZero();
        assertThat(service.settleCalls).isEmpty();
        assertThat(service.findCalls).isEqualTo(1);
    }

    @Test
    void settlesAcrossTenantsAndReturnsSettledCount() {
        FakeOrderFulfillmentService service = new FakeOrderFulfillmentService((tenantId, orderId) -> orderId != 3L);
        service.batches.add(List.of(
                new SettlementCandidate(1L, 10L),
                new SettlementCandidate(2L, 20L),
                new SettlementCandidate(3L, 10L)));
        OrderSettlementScheduler scheduler = new OrderSettlementScheduler(service, 200, 20);

        int settled = scheduler.scanAndSettleDueOrders();

        assertThat(settled).isEqualTo(2);
        assertThat(service.settleCalls).containsExactly("10:1", "20:2", "10:3");
        assertThat(service.findCalls).isEqualTo(1);
    }

    @Test
    void failingCandidateIsSkippedAndRestOfBatchSettles() {
        FakeOrderFulfillmentService service = new FakeOrderFulfillmentService((tenantId, orderId) -> {
            if (orderId == 2L) {
                throw new IllegalStateException("boom");
            }
            return true;
        });
        service.batches.add(List.of(
                new SettlementCandidate(1L, 10L),
                new SettlementCandidate(2L, 20L),
                new SettlementCandidate(3L, 30L)));
        OrderSettlementScheduler scheduler = new OrderSettlementScheduler(service, 200, 20);

        int settled = scheduler.scanAndSettleDueOrders();

        assertThat(settled).isEqualTo(2);
        assertThat(service.settleCalls).containsExactly("10:1", "20:2", "30:3");
    }

    @Test
    void stopsWhenBatchSmallerThanBatchSize() {
        FakeOrderFulfillmentService service = new FakeOrderFulfillmentService((tenantId, orderId) -> true);
        service.batches.add(List.of(new SettlementCandidate(1L, 10L), new SettlementCandidate(2L, 20L)));
        service.batches.add(List.of(new SettlementCandidate(3L, 10L)));
        OrderSettlementScheduler scheduler = new OrderSettlementScheduler(service, 2, 20);

        int settled = scheduler.scanAndSettleDueOrders();

        assertThat(settled).isEqualTo(3);
        assertThat(service.findCalls).isEqualTo(2);
        assertThat(service.settleCalls).containsExactly("10:1", "20:2", "10:3");
    }

    @Test
    void stopsWhenMaxBatchesPerRunReached() {
        FakeOrderFulfillmentService service = new FakeOrderFulfillmentService((tenantId, orderId) -> true);
        service.repeatFullBatch = true;
        OrderSettlementScheduler scheduler = new OrderSettlementScheduler(service, 2, 3);

        int settled = scheduler.scanAndSettleDueOrders();

        assertThat(settled).isEqualTo(6);
        assertThat(service.findCalls).isEqualTo(3);
    }

    @Test
    void stopsWhenFullBatchMakesNoSettledProgress() {
        FakeOrderFulfillmentService service = new FakeOrderFulfillmentService((tenantId, orderId) -> {
            if (orderId == 2L) {
                throw new IllegalStateException("boom");
            }
            return false;
        });
        service.batches.add(List.of(
                new SettlementCandidate(1L, 10L),
                new SettlementCandidate(2L, 20L)));
        OrderSettlementScheduler scheduler = new OrderSettlementScheduler(service, 2, 20);

        int settled = scheduler.scanAndSettleDueOrders();

        assertThat(settled).isZero();
        assertThat(service.findCalls).isEqualTo(1);
    }

    @Test
    void annotationsMatchSchedulerContract() throws NoSuchMethodException {
        Method method = OrderSettlementScheduler.class.getMethod("scanAndSettleDueOrders");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        SchedulerLock lock = method.getAnnotation(SchedulerLock.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString()).isEqualTo("${dms.order.settlement-scan-delay-ms:60000}");
        assertThat(scheduled.initialDelayString())
                .isEqualTo("${dms.order.settlement-scan-initial-delay-ms:15000}");
        assertThat(lock).isNotNull();
        assertThat(lock.name()).isEqualTo("dms:order:settle-scan");
        assertThat(lock.lockAtMostFor()).isEqualTo("PT5M");
        assertThat(lock.lockAtLeastFor()).isEqualTo("PT5S");
    }

    private static final class FakeOrderFulfillmentService extends OrderFulfillmentService {

        private final Deque<List<SettlementCandidate>> batches = new ArrayDeque<>();
        private final BiFunction<Long, Long, Boolean> settleHandler;
        private final List<String> settleCalls = new ArrayList<>();
        private int findCalls;
        private boolean repeatFullBatch;

        private FakeOrderFulfillmentService(BiFunction<Long, Long, Boolean> settleHandler) {
            super(null, null, null, null, null);
            this.settleHandler = settleHandler;
        }

        @Override
        public List<SettlementCandidate> findDueCandidates(int batchSize) {
            findCalls++;
            if (repeatFullBatch) {
                return List.of(new SettlementCandidate(1L, 10L), new SettlementCandidate(2L, 20L));
            }
            List<SettlementCandidate> batch = batches.poll();
            return batch == null ? List.of() : batch;
        }

        @Override
        public boolean settleOrderInNewTx(long tenantId, long orderId) {
            settleCalls.add(tenantId + ":" + orderId);
            return settleHandler.apply(tenantId, orderId);
        }
    }
}
