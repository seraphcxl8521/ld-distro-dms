package com.ld.dms.integration.api;

/**
 * 出站打款对外 Facade：统一三态契约 executePayout / queryPayout。
 */
public interface PayoutGatewayFacade {

    PayoutExecuteResult executePayout(PayoutExecuteCommand command);

    PayoutQueryResult queryPayout(PayoutQueryCommand command);
}
