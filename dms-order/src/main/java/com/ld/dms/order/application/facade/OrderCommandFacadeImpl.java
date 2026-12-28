package com.ld.dms.order.application.facade;

import com.ld.dms.order.api.OrderCommandFacade;
import com.ld.dms.order.application.command.OrderCreationService;
import com.ld.dms.order.application.command.OrderFulfillmentService;
import com.ld.dms.order.application.command.ReverseOrderService;
import org.springframework.stereotype.Service;

/**
 * 订单写侧命令门面实现：委托正向落单、履约状态机与逆向三态服务。
 */
@Service
public class OrderCommandFacadeImpl implements OrderCommandFacade {

    private final OrderCreationService orderCreationService;
    private final OrderFulfillmentService orderFulfillmentService;
    private final ReverseOrderService reverseOrderService;

    public OrderCommandFacadeImpl(OrderCreationService orderCreationService,
                                  OrderFulfillmentService orderFulfillmentService,
                                  ReverseOrderService reverseOrderService) {
        this.orderCreationService = orderCreationService;
        this.orderFulfillmentService = orderFulfillmentService;
        this.reverseOrderService = reverseOrderService;
    }

    @Override
    public OrderCommandResult createPaidOrder(CreatePaidOrderCommand command) {
        return orderCreationService.createPaidOrder(command);
    }

    @Override
    public OrderCommandResult markShipped(MarkOrderShippedCommand command) {
        return orderFulfillmentService.markShipped(command);
    }

    @Override
    public OrderCommandResult markReceived(MarkOrderReceivedCommand command) {
        return orderFulfillmentService.markReceived(command);
    }

    @Override
    public OrderCommandResult markCompleted(MarkOrderCompletedCommand command) {
        return orderFulfillmentService.markCompleted(command);
    }

    @Override
    public ReverseOrderCommandResult applyReverseOrder(ApplyReverseOrderCommand command) {
        return reverseOrderService.applyReverseOrder(command);
    }

    @Override
    public ReverseOrderCommandResult refundReverseOrder(RefundReverseOrderCommand command) {
        return reverseOrderService.refundReverseOrder(command);
    }

    @Override
    public ReverseOrderCommandResult closeReverseOrder(CloseReverseOrderCommand command) {
        return reverseOrderService.closeReverseOrder(command);
    }
}
