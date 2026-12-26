package com.ld.dms.integration.api;

/**
 * 外部回调防腐层 Facade：负责验签、防重与事件入库。
 */
public interface OpenCallbackFacade {

    void handleCallback(String channelCode, String eventId, String payloadJson);
}
