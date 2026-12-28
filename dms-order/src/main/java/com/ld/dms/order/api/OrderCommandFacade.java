package com.ld.dms.order.api;

import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;

import java.util.List;

/**
 * 订单写侧命令门面：供上游回调防腐层与集成测试调用，外部商城为唯一交易事实源。
 */
public interface OrderCommandFacade {

    OrderCommandResult createPaidOrder(CreatePaidOrderCommand command);

    OrderCommandResult markShipped(MarkOrderShippedCommand command);

    OrderCommandResult markReceived(MarkOrderReceivedCommand command);

    OrderCommandResult markCompleted(MarkOrderCompletedCommand command);

    ReverseOrderCommandResult applyReverseOrder(ApplyReverseOrderCommand command);

    ReverseOrderCommandResult refundReverseOrder(RefundReverseOrderCommand command);

    ReverseOrderCommandResult closeReverseOrder(CloseReverseOrderCommand command);

    /**
     * 正向支付落单命令：isSelfPurchase 为空时按 false 处理；commissionableAmount 为空时默认等于 paidAmount。
     */
    record CreatePaidOrderCommand(String channelCode,
                                  String externalOrderNo,
                                  long directDistributorId,
                                  String buyerExternalId,
                                  Boolean isSelfPurchase,
                                  long totalPaidAmount,
                                  long freightAmount,
                                  List<ItemInput> items) {
    }

    record ItemInput(String externalItemId,
                     String externalSkuId,
                     String externalCategoryId,
                     String skuName,
                     int quantity,
                     long paidAmount,
                     Long commissionableAmount) {
    }

    record MarkOrderShippedCommand(String channelCode, String externalOrderNo) {
    }

    record MarkOrderReceivedCommand(String channelCode, String externalOrderNo) {
    }

    record MarkOrderCompletedCommand(String channelCode, String externalOrderNo) {
    }

    /**
     * 逆向订单行输入：externalItemId 与 orderItemId 至少指定一个；refundQuantity 仅在退货场景使用。
     */
    record ReverseItemInput(String externalItemId,
                            Long orderItemId,
                            long refundAmount,
                            int refundQuantity) {
    }

    record ApplyReverseOrderCommand(String channelCode,
                                    String externalOrderNo,
                                    String externalReverseNo,
                                    ReverseType reverseType,
                                    long refundAmount,
                                    List<ReverseItemInput> items) {
    }

    record RefundReverseOrderCommand(String channelCode,
                                     String externalOrderNo,
                                     String externalReverseNo,
                                     ReverseType reverseType,
                                     long refundAmount,
                                     List<ReverseItemInput> items) {
    }

    record CloseReverseOrderCommand(String channelCode,
                                    String externalOrderNo,
                                    String externalReverseNo) {
    }

    record OrderCommandResult(long orderId,
                              String orderNo,
                              OrderStatus orderStatus,
                              boolean idempotentReplay) {
    }

    record ReverseOrderCommandResult(long reverseOrderId,
                                     String reverseNo,
                                     ReverseOrderStatus status,
                                     long orderId,
                                     String orderNo,
                                     OrderStatus orderStatus,
                                     boolean idempotentReplay) {
    }
}
