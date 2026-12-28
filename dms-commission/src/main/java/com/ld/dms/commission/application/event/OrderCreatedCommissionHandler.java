package com.ld.dms.commission.application.event;

import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionCalculatedPayload;
import com.ld.dms.commission.api.CommissionOutboxEvents.CommissionLedgerItem;
import com.ld.dms.commission.domain.AttributionChainNode;
import com.ld.dms.commission.domain.CommissionCalculationResult;
import com.ld.dms.commission.domain.CommissionCalculator;
import com.ld.dms.commission.domain.CommissionLine;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.domain.OrderItemCommissionInput;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.commission.domain.TenantCommissionPolicy;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.money.Money;
import com.ld.dms.common.outbox.EventConsumeIdempotencyPort;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 消费 DistributionOrderCreated：订单锁 + 幂等抢占 + 租户策略算佣 + 落库 PENDING 明细 + 聚合 CommissionCalculated 事件。
 */
@Service
public class OrderCreatedCommissionHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderCreatedCommissionHandler.class);
    private static final CommissionCalculator CALCULATOR = new CommissionCalculator();

    private final CommissionRecordMapper commissionRecordMapper;
    private final ActiveRuleProvider activeRuleProvider;
    private final TenantQueryFacade tenantQueryFacade;
    private final CommissionProperties commissionProperties;
    private final EventConsumeIdempotencyPort eventConsumeIdempotencyPort;
    private final CommissionOutboxSupport commissionOutboxSupport;
    private final CommissionOrderLockSupport commissionOrderLockSupport;
    private final TransactionTemplate transactionTemplate;

    public OrderCreatedCommissionHandler(CommissionRecordMapper commissionRecordMapper,
                                         ActiveRuleProvider activeRuleProvider,
                                         TenantQueryFacade tenantQueryFacade,
                                         CommissionProperties commissionProperties,
                                         EventConsumeIdempotencyPort eventConsumeIdempotencyPort,
                                         CommissionOutboxSupport commissionOutboxSupport,
                                         CommissionOrderLockSupport commissionOrderLockSupport,
                                         PlatformTransactionManager transactionManager) {
        this.commissionRecordMapper = Objects.requireNonNull(commissionRecordMapper, "commissionRecordMapper");
        this.activeRuleProvider = Objects.requireNonNull(activeRuleProvider, "activeRuleProvider");
        this.tenantQueryFacade = Objects.requireNonNull(tenantQueryFacade, "tenantQueryFacade");
        this.commissionProperties = Objects.requireNonNull(commissionProperties, "commissionProperties");
        this.eventConsumeIdempotencyPort = Objects.requireNonNull(eventConsumeIdempotencyPort, "eventConsumeIdempotencyPort");
        this.commissionOutboxSupport = Objects.requireNonNull(commissionOutboxSupport, "commissionOutboxSupport");
        this.commissionOrderLockSupport = Objects.requireNonNull(commissionOrderLockSupport, "commissionOrderLockSupport");
        this.transactionTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
    }

    public void handle(OrderCreatedEventInput input) {
        Objects.requireNonNull(input, "input");
        TenantContext.runInTenant(input.tenantId(), () -> commissionOrderLockSupport.runWithOrderLock(
                input.tenantId(), input.orderId(), () -> transactionTemplate.executeWithoutResult(status -> doHandle(input))));
    }

    private void doHandle(OrderCreatedEventInput input) {
        long tenantId = input.tenantId();
        long orderId = input.orderId();
        if (!eventConsumeIdempotencyPort.tryAcquire(tenantId, CommissionEventConstants.GROUP_ORDER_CREATED,
                CommissionEventConstants.orderCreatedKey(orderId))) {
            return;
        }
        Optional<ActiveRuleSnapshot> ruleSnapshot = activeRuleProvider.getActiveDefaultRule(tenantId);
        if (ruleSnapshot.isEmpty()) {
            log.warn("COMMISSION_ORDER_CREATED_NO_ACTIVE_RULE tenantId={} orderId={} orderNo={}",
                    tenantId, orderId, input.orderNo());
            return;
        }
        TenantCommissionPolicy policy = new TenantCommissionPolicy(
                input.selfPurchaseEnabled(),
                tenantQueryFacade.getTenantSetting(tenantId).maxCommissionDepth(),
                RateBps.of(commissionProperties.getMaxTotalRateBps()));
        List<AttributionChainNode> chain = input.attributionChain().stream()
                .map(node -> new AttributionChainNode(node.distributorId(), node.tierLevel()))
                .toList();

        List<CommissionLedgerItem> ledgerItems = new ArrayList<>();
        for (OrderCreatedEventInput.OrderItemInput item : input.items()) {
            OrderItemCommissionInput domainInput = new OrderItemCommissionInput(
                    orderId,
                    item.orderItemId(),
                    item.externalSkuId(),
                    item.externalCategoryId(),
                    item.quantity(),
                    Money.ofCents(item.commissionableAmount()),
                    input.isSelfPurchase(),
                    chain,
                    policy);
            CommissionCalculationResult result = CALCULATOR.calculate(
                    domainInput, ruleSnapshot.get().defaultRule(), ruleSnapshot.get().overrides());
            for (CommissionLine line : result.lines()) {
                insertRecord(tenantId, line, ledgerItems);
            }
        }
        if (!ledgerItems.isEmpty()) {
            commissionOutboxSupport.publishCalculated(new CommissionCalculatedPayload(
                    tenantId, orderId, input.orderNo(), ledgerItems, LocalDateTime.now()));
        }
    }

    private void insertRecord(long tenantId, CommissionLine line, List<CommissionLedgerItem> ledgerItems) {
        CommissionRecordEntity entity = new CommissionRecordEntity();
        entity.setTenantId(tenantId);
        entity.setOrderId(line.orderId());
        entity.setOrderItemId(line.orderItemId());
        entity.setBeneficiaryDistributorId(line.beneficiaryDistributorId());
        entity.setCommissionType(line.commissionType());
        entity.setDepthLevel(line.depthLevel());
        entity.setCommissionableAmount(line.commissionableAmount().cents());
        entity.setRateBps(line.rateBps().value());
        entity.setCommissionAmount(line.commissionAmount().cents());
        entity.setReversedAmount(0L);
        entity.setStatus(CommissionStatus.PENDING);
        try {
            commissionRecordMapper.insert(entity);
            ledgerItems.add(new CommissionLedgerItem(
                    entity.getId(),
                    line.beneficiaryDistributorId(),
                    line.commissionAmount().cents()));
        } catch (DuplicateKeyException e) {
            log.info("COMMISSION_RECORD_DUPLICATE_SKIPPED tenantId={} orderId={} orderItemId={} "
                            + "beneficiaryDistributorId={} commissionType={}",
                    tenantId, line.orderId(), line.orderItemId(),
                    line.beneficiaryDistributorId(), line.commissionType());
        }
    }
}
