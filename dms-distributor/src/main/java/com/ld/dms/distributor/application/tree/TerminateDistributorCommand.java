package com.ld.dms.distributor.application.tree;

/**
 * 清退命令：forceClearanceConfirmed 为人工核销结清确认标记。
 */
public record TerminateDistributorCommand(String reason, boolean forceClearanceConfirmed) {
}
