package com.ld.dms.app.scheduler;

import com.ld.dms.settlement.application.payout.PayoutExecutionService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 跨租户定时扫描到期打款单查单并对账收敛；ShedLock 防止多节点重复执行。
 */
@Component
public class PayoutQueryScheduler {

    static final int DEFAULT_BATCH_SIZE = 200;
    static final int MAX_BATCH_SIZE = 200;
    static final int DEFAULT_MAX_ROUNDS = 20;

    private final PayoutExecutionService payoutExecutionService;
    private final int batchSize;
    private final int maxRounds;

    @Autowired
    PayoutQueryScheduler(PayoutExecutionService payoutExecutionService,
                         @Value("${dms.settlement.payout-query-batch-size:200}") int batchSize,
                         @Value("${dms.settlement.payout-query-max-rounds:20}") int maxRounds) {
        this.payoutExecutionService = payoutExecutionService;
        this.batchSize = normalizeBatchSize(batchSize);
        this.maxRounds = maxRounds <= 0 ? DEFAULT_MAX_ROUNDS : maxRounds;
    }

    @Scheduled(fixedDelayString = "${dms.settlement.payout-query-delay-ms:60000}",
            initialDelayString = "${dms.settlement.payout-query-initial-delay-ms:30000}")
    @SchedulerLock(name = "dms:settlement:payout-query-scan", lockAtMostFor = "PT5M", lockAtLeastFor = "PT5S")
    public Integer scanAndReconcileDuePayouts() {
        int totalProcessed = 0;
        for (int round = 0; round < maxRounds; round++) {
            int processed = payoutExecutionService.queryAndReconcileDuePayouts(batchSize);
            totalProcessed += processed;
            if (processed < batchSize) {
                break;
            }
        }
        return totalProcessed;
    }

    private static int normalizeBatchSize(int batchSize) {
        if (batchSize <= 0) {
            return DEFAULT_BATCH_SIZE;
        }
        return Math.min(batchSize, MAX_BATCH_SIZE);
    }
}
