package com.ld.dms.distributor.application.tree;

/**
 * 移线结果：受影响子树节点数含被移节点本身。
 */
public record ReparentResultView(long distributorId,
                                 long oldParentId,
                                 long newParentId,
                                 String oldAncestorPath,
                                 String newAncestorPath,
                                 int affectedSubtreeCount) {
}
