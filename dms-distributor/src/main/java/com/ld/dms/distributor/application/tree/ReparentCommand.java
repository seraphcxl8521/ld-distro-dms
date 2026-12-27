package com.ld.dms.distributor.application.tree;

/**
 * 移线命令：newParentId 为 0 表示移至根节点。
 */
public record ReparentCommand(long newParentId, String reason) {
}
