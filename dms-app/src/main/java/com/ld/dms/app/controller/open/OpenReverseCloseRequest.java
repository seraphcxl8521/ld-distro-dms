package com.ld.dms.app.controller.open;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;

/**
 * 开放回调逆向关闭请求；closedAt 可选。
 */
public record OpenReverseCloseRequest(
        @NotBlank(message = "externalOrderNo 不能为空") String externalOrderNo,
        @NotBlank(message = "externalReverseNo 不能为空") String externalReverseNo,
        LocalDateTime closedAt) {
}
