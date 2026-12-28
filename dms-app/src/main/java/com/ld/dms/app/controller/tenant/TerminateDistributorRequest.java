package com.ld.dms.app.controller.tenant;

public record TerminateDistributorRequest(String reason, boolean forceClearanceConfirmed) {
}
