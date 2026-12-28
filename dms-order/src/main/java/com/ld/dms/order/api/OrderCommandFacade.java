package com.ld.dms.order.api;

import com.ld.dms.order.domain.OrderStatus;
import com.ld.dms.order.domain.ReverseOrderStatus;
import com.ld.dms.order.domain.ReverseType;

import java.time.LocalDateTime;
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
     * 正向支付落单命令：isSelfPurchase 为空时按 false 处理；commissionableAmount 为空时默认等于 paidAmount；
     * paidAt 为空时回退服务端当前时间。
     */
    record CreatePaidOrderCommand(String channelCode,
                                  String externalOrderNo,
                                  long directDistributorId,
                                  String buyerExternalId,
                                  Boolean isSelfPurchase,
                                  long totalPaidAmount,
                                  long freightAmount,
                                  List<ItemInput> items,
                                  LocalDateTime paidAt) {

        public CreatePaidOrderCommand(String channelCode,
                                      String externalOrderNo,
                                      long directDistributorId,
                                      String buyerExternalId,
                                      Boolean isSelfPurchase,
                                      long totalPaidAmount,
                                      long freightAmount,
                                      List<ItemInput> items) {
            this(channelCode, externalOrderNo, directDistributorId, buyerExternalId, isSelfPurchase,
                    totalPaidAmount, freightAmount, items, null);
        }
    }

    record ItemInput(String externalItemId,
                     String externalSkuId,
                     String externalCategoryId,
                     String skuName,
                     int quantity,
                     long paidAmount,
                     Long commissionableAmount) {
    }

    record MarkOrderShippedCommand(String channelCode, String externalOrderNo, LocalDateTime shippedAt) {

        public MarkOrderShippedCommand(String channelCode, String externalOrderNo) {
            this(channelCode, externalOrderNo, null);
        }
    }

    record MarkOrderReceivedCommand(String channelCode, String externalOrderNo, LocalDateTime receivedAt) {

        public MarkOrderReceivedCommand(String channelCode, String externalOrderNo) {
            this(channelCode, externalOrderNo, null);
        }
    }

    record MarkOrderCompletedCommand(String channelCode, String externalOrderNo, LocalDateTime receivedAt) {

        public MarkOrderCompletedCommand(String channelCode, String externalOrderNo) {
            this(channelCode, externalOrderNo, null);
        }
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
                                    List<ReverseItemInput> items,
                                    LocalDateTime appliedAt) {

        public ApplyReverseOrderCommand(String channelCode,
                                        String externalOrderNo,
                                        String externalReverseNo,
                                        ReverseType reverseType,
                                        long refundAmount,
                                        List<ReverseItemInput> items) {
            this(channelCode, externalOrderNo, externalReverseNo, reverseType, refundAmount, items, null);
        }
    }

    record RefundReverseOrderCommand(String channelCode,
                                     String externalOrderNo,
                                     String externalReverseNo,
                                     ReverseType reverseType,
                                     long refundAmount,
                                     List<ReverseItemInput> items,
                                     LocalDateTime refundedAt) {

        public RefundReverseOrderCommand(String channelCode,
                                         String externalOrderNo,
                                         String externalReverseNo,
                                         ReverseType reverseType,
                                         long refundAmount,
                                         List<ReverseItemInput> items) {
            this(channelCode, externalOrderNo, externalReverseNo, reverseType, refundAmount, items, null);
        }
    }

    record CloseReverseOrderCommand(String channelCode,
                                    String externalOrderNo,
                                    String externalReverseNo,
                                    LocalDateTime closedAt) {

        public CloseReverseOrderCommand(String channelCode,
                                        String externalOrderNo,
                                        String externalReverseNo) {
            this(channelCode, externalOrderNo, externalReverseNo, null);
        }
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
