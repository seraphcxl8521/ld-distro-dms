package com.ld.dms.app.controller.tenant;

public record ActivateRuleRequest(Boolean setDefault) {

    boolean effectiveSetDefault() {
        return setDefault == null || setDefault;
    }
}
