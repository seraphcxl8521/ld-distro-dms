package com.ld.dms.app.scheduler;

import com.ld.dms.order.application.command.OrderFulfillmentService;
import com.ld.dms.order.infrastructure.mapper.DistributionOrderMapper;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 跨租户定时扫描到期订单并逐笔独立事务结算；ShedLock 防止多节点重复执行。
 */
@Component
public class OrderSettlementScheduler {

    private static final Logger log = LoggerFactory.getLogger(OrderSettlementScheduler.class);

    static final int DEFAULT_BATCH_SIZE = 200;
    static final int MAX_BATCHES_PER_RUN = 20;

    private final OrderFulfillmentService orderFulfillmentService;
    private final int batchSize;
    private final int maxBatchesPerRun;

    @Autowired
    public OrderSettlementScheduler(OrderFulfillmentService orderFulfillmentService) {
        this(orderFulfillmentService, DEFAULT_BATCH_SIZE, MAX_BATCHES_PER_RUN);
    }

    OrderSettlementScheduler(OrderFulfillmentService orderFulfillmentService,
                             int batchSize,
                             int maxBatchesPerRun) {
        this.orderFulfillmentService = orderFulfillmentService;
        this.batchSize = batchSize;
        this.maxBatchesPerRun = maxBatchesPerRun;
    }

    @Scheduled(fixedDelayString = "${dms.order.settlement-scan-delay-ms:60000}",
            initialDelayString = "${dms.order.settlement-scan-initial-delay-ms:15000}")
    @SchedulerLock(name = "dms:order:settle-scan", lockAtMostFor = "PT5M", lockAtLeastFor = "PT5S")
    public Integer scanAndSettleDueOrders() {
        int totalSettled = 0;
        for (int batch = 0; batch < maxBatchesPerRun; batch++) {
            List<DistributionOrderMapper.SettlementCandidate> candidates =
                    orderFulfillmentService.findDueCandidates(batchSize);
            if (candidates == null || candidates.isEmpty()) {
                break;
            }
            int settledInBatch = 0;
            for (DistributionOrderMapper.SettlementCandidate candidate : candidates) {
                long orderId = candidate.id();
                long tenantId = candidate.tenantId();
                try {
                    if (orderFulfillmentService.settleOrderInNewTx(tenantId, orderId)) {
                        settledInBatch++;
                    }
                } catch (Exception ex) {
                    log.warn("Failed to settle orderId={} tenantId={}", orderId, tenantId, ex);
                }
            }
            totalSettled += settledInBatch;
            if (candidates.size() < batchSize || settledInBatch == 0) {
                break;
            }
        }
        return totalSettled;
    }
}
