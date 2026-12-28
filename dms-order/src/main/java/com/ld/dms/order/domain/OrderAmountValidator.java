package com.ld.dms.order.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.order.api.OrderCommandFacade.CreatePaidOrderCommand;
import com.ld.dms.order.api.OrderCommandFacade.ItemInput;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 正向落单金额与行明细纯领域校验器（010 第 1 节）：
 * 金额守恒 sum(item.paidAmount) + freightAmount == totalPaidAmount；单行 0 <= commissionable <= paid；整单 commissionable > 0。
 */
public final class OrderAmountValidator {

    private OrderAmountValidator() {
    }

    /**
     * 校验命令并返回整单 commissionableAmount（未显式传入时取 item.paidAmount）。
     */
    public static long validate(CreatePaidOrderCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "落单命令不能为空");
        }
        List<ItemInput> items = command.items();
        if (items == null || items.isEmpty()) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单至少包含 1 条订单行");
        }
        if (command.totalPaidAmount() < 0 || command.freightAmount() < 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单金额不能为负数");
        }

        Set<String> externalItemIds = new HashSet<>();
        long paidSum = 0;
        long commissionableSum = 0;
        for (ItemInput item : items) {
            if (item == null || item.externalItemId() == null || item.externalItemId().isBlank()) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "订单行 externalItemId 不能为空");
            }
            if (!externalItemIds.add(item.externalItemId())) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "订单行 externalItemId 重复: " + item.externalItemId());
            }
            if (item.quantity() <= 0) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "订单行数量必须大于 0: " + item.externalItemId());
            }
            if (item.paidAmount() < 0) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "订单行实付金额不能为负数: " + item.externalItemId());
            }
            long effectiveCommissionable = item.commissionableAmount() != null
                    ? item.commissionableAmount()
                    : item.paidAmount();
            if (effectiveCommissionable < 0 || effectiveCommissionable > item.paidAmount()) {
                throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                        "订单行可分润金额须在 [0, paidAmount] 内: " + item.externalItemId());
            }
            paidSum = Math.addExact(paidSum, item.paidAmount());
            commissionableSum = Math.addExact(commissionableSum, effectiveCommissionable);
        }

        if (Math.addExact(paidSum, command.freightAmount()) != command.totalPaidAmount()) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID,
                    "订单行实付合计加运费必须等于整单实付金额");
        }
        if (commissionableSum <= 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_INVALID, "整单可分润金额必须大于 0");
        }
        return commissionableSum;
    }

    /**
     * 幂等重放指纹比对：distributorId、totalPaidAmount、commissionableAmount、订单行数全部一致才视为同一单。
     */
    public static boolean matchesFingerprint(DistributionOrderEntity existingOrder,
                                             int existingItemCount,
                                             CreatePaidOrderCommand command,
                                             long computedCommissionable) {
        if (existingOrder == null || command == null || command.items() == null) {
            return false;
        }
        if (existingOrder.getDistributorId() == null
                || existingOrder.getTotalPaidAmount() == null
                || existingOrder.getCommissionableAmount() == null) {
            return false;
        }
        return existingOrder.getDistributorId() == command.directDistributorId()
                && existingOrder.getTotalPaidAmount() == command.totalPaidAmount()
                && existingOrder.getCommissionableAmount() == computedCommissionable
                && existingItemCount == command.items().size();
    }
}
