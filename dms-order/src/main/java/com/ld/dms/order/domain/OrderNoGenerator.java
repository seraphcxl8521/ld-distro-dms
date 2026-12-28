package com.ld.dms.order.domain;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;

/**
 * 正逆向订单号生成器：使用雪花 ID 生成全局唯一编号，前缀区分正向与逆向单据。
 */
public final class OrderNoGenerator {

    private static final String ORDER_NO_PREFIX = "ORD";
    private static final String REVERSE_NO_PREFIX = "REV";

    private OrderNoGenerator() {
    }

    public static String generateOrderNo() {
        return ORDER_NO_PREFIX + IdWorker.getIdStr();
    }

    public static String generateReverseNo() {
        return REVERSE_NO_PREFIX + IdWorker.getIdStr();
    }
}
