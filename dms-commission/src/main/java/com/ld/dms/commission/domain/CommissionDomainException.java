package com.ld.dms.commission.domain;

/**
 * 分润领域校验失败异常，携带简洁错误消息，不依赖框架。
 */
public class CommissionDomainException extends IllegalArgumentException {
    public CommissionDomainException(String message) {
        super(message);
    }
}
