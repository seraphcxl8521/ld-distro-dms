package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.NotBlank;

public record RejectDistributorRequest(@NotBlank(message = "拒绝原因不能为空") String reason) {
}
